package com.pausa.android

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.pausa.android.core.audio.SessionControllerSnapshot
import com.pausa.android.core.domain.model.SessionState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectorScopingRecompositionTest {
    @Test
    fun keepScreenOnEffect_causesZeroRootRecompositionsAcross50RecordingSnapshots() =
        runTest {
            val snapshotFlow =
                MutableStateFlow(
                    SessionControllerSnapshot(
                        state = SessionState.RECORDING,
                        durationActiveMs = 0L,
                    ),
                )

            // Baseline (before): collecting snapshot at root recomposes root on every 50 Hz tick.
            var baselineRootCompositions = 0
            runComposeSession(
                content = {
                    val snapshot by snapshotFlow.collectAsState()
                    val keepScreenOn = shouldKeepScreenOn(snapshot.state)
                    SideEffect {
                        // Force reading keepScreenOn in root scope just like the old MainActivity.setContent.
                        check(keepScreenOn)
                        baselineRootCompositions++
                    }
                },
                action = {
                    emitRecordingTicks(snapshotFlow, count = 50)
                },
            )
            assertEquals(
                "Baseline unscoped root collector should recompose on every recording tick",
                51,
                baselineRootCompositions,
            )

            // After: KeepScreenOnEffect isolates collection outside root content.
            val scopedSnapshotFlow =
                MutableStateFlow(
                    SessionControllerSnapshot(
                        state = SessionState.RECORDING,
                        durationActiveMs = 0L,
                    ),
                )
            var scopedRootCompositions = 0
            val flagChanges = mutableListOf<Boolean>()

            runComposeSession(
                content = {
                    KeepScreenOnEffect(
                        snapshotFlow = scopedSnapshotFlow,
                        onKeepScreenOnChanged = { flagChanges.add(it) },
                    )
                    SideEffect {
                        scopedRootCompositions++
                    }
                },
                action = {
                    emitRecordingTicks(scopedSnapshotFlow, count = 50)
                },
            )

            assertEquals(
                "Scoped KeepScreenOnEffect must cause 0 root recompositions during 50 recording ticks",
                1,
                scopedRootCompositions,
            )
            // Initial composition sets true; disposal clears to false.
            assertEquals(listOf(true, false), flagChanges)
        }

    @Test
    fun keepScreenOnEffect_setsAndClearsFlagAcrossAllSessionStateTransitions() =
        runTest {
            val snapshotFlow = MutableStateFlow(SessionControllerSnapshot(state = SessionState.IDLE))
            var currentFlag = false
            val history = mutableListOf<Boolean>()

            runComposeSession(
                content = {
                    KeepScreenOnEffect(
                        snapshotFlow = snapshotFlow,
                        onKeepScreenOnChanged = { enabled ->
                            currentFlag = enabled
                            history.add(enabled)
                        },
                    )
                },
                action = {
                    assertFalse("IDLE must not keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.COUNTDOWN)
                    pumpComposition()
                    assertTrue("COUNTDOWN must keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.RECORDING)
                    pumpComposition()
                    assertTrue("RECORDING must keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.USER_PAUSED)
                    pumpComposition()
                    assertTrue("USER_PAUSED must keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.FINALIZING)
                    pumpComposition()
                    assertFalse("FINALIZING must clear keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.RECORDING)
                    pumpComposition()
                    assertTrue("Re-entering RECORDING must set keep screen on", currentFlag)

                    snapshotFlow.value = snapshotFlow.value.copy(state = SessionState.RECOVER_OR_DISCARD)
                    pumpComposition()
                    assertFalse("RECOVER_OR_DISCARD must clear keep screen on", currentFlag)
                },
            )

            assertFalse("Disposing KeepScreenOnEffect must leave flag cleared", currentFlag)
            assertTrue(history.isNotEmpty())
        }

    @Test
    fun sessionRouteSynchronizer_causesZeroHostRecompositionsAcross50RecordingSnapshots() =
        runTest {
            val snapshotFlow =
                MutableStateFlow(
                    SessionControllerSnapshot(
                        state = SessionState.RECORDING,
                        durationActiveMs = 0L,
                    ),
                )

            // Baseline (before): collecting snapshot at top of PausaNavHostLoaded recomposes host on every tick.
            var baselineHostCompositions = 0
            runComposeSession(
                content = {
                    val snapshot by snapshotFlow.collectAsState()
                    val currentState = snapshot.state
                    SideEffect {
                        check(currentState == SessionState.RECORDING)
                        baselineHostCompositions++
                    }
                },
                action = {
                    emitRecordingTicks(snapshotFlow, count = 50)
                },
            )
            assertEquals(51, baselineHostCompositions)

            // After: SessionRouteSynchronizer deduplicates SessionState and isolates collection.
            val scopedSnapshotFlow =
                MutableStateFlow(
                    SessionControllerSnapshot(
                        state = SessionState.RECORDING,
                        durationActiveMs = 0L,
                    ),
                )
            var scopedHostCompositions = 0
            val syncedEvents = mutableListOf<Pair<SessionState, String?>>()
            var lastReportSessionId by mutableStateOf<String?>(null)

            runComposeSession(
                content = {
                    SessionRouteSynchronizer(
                        snapshotFlow = scopedSnapshotFlow,
                        lastReportSessionId = lastReportSessionId,
                        onSyncRoute = { state, reportId ->
                            syncedEvents.add(state to reportId)
                        },
                    )
                    SideEffect {
                        scopedHostCompositions++
                    }
                },
                action = {
                    assertEquals(listOf(SessionState.RECORDING to null), syncedEvents)

                    emitRecordingTicks(scopedSnapshotFlow, count = 50)
                    assertEquals(
                        "50 unchanged RECORDING snapshots must cause 0 host recompositions",
                        1,
                        scopedHostCompositions,
                    )
                    assertEquals(
                        "50 unchanged RECORDING snapshots must not re-run route sync",
                        1,
                        syncedEvents.size,
                    )

                    // Transitioning state triggers route sync.
                    scopedSnapshotFlow.value = scopedSnapshotFlow.value.copy(state = SessionState.FINALIZING)
                    pumpComposition()
                    scopedSnapshotFlow.value = scopedSnapshotFlow.value.copy(state = SessionState.REVIEW)
                    pumpComposition()
                    lastReportSessionId = "session-42"
                    pumpComposition()

                    assertEquals(
                        listOf(
                            SessionState.RECORDING to null,
                            SessionState.FINALIZING to null,
                            SessionState.REVIEW to null,
                            SessionState.REVIEW to "session-42",
                        ),
                        syncedEvents,
                    )
                },
            )
        }

    private suspend fun ComposeTestHarness.emitRecordingTicks(
        flow: MutableStateFlow<SessionControllerSnapshot>,
        count: Int,
    ) {
        for (i in 1..count) {
            flow.value =
                flow.value.copy(
                    durationActiveMs = i * 20L,
                    currentLevelNormalized = (i % 10) / 10f,
                    recentAmplitudes = List(60) { ((i + it) % 10) / 10f },
                    pulseTick = i.toLong(),
                )
            pumpComposition()
        }
    }

    private class ComposeTestHarness(
        private val testScope: TestScope,
        private val frameClock: ManualFrameClock,
    ) {
        fun pumpComposition() {
            testScope.advanceUntilIdle()
            Snapshot.sendApplyNotifications()
            testScope.advanceUntilIdle()
            frameClock.sendFrame(testScope.testScheduler.currentTime * 1_000_000L)
            testScope.advanceUntilIdle()
        }
    }

    private suspend fun TestScope.runComposeSession(
        content: @Composable () -> Unit,
        action: suspend ComposeTestHarness.() -> Unit,
    ) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val frameClock = ManualFrameClock()
        val recomposer = Recomposer(dispatcher + frameClock)
        val recomposerJob =
            launch(dispatcher + frameClock, start = CoroutineStart.UNDISPATCHED) {
                recomposer.runRecomposeAndApplyChanges()
            }
        val composition = Composition(UnitApplier(), recomposer)
        val harness = ComposeTestHarness(this, frameClock)
        try {
            composition.setContent(content)
            harness.pumpComposition()
            harness.action()
        } finally {
            composition.dispose()
            harness.pumpComposition()
            recomposer.cancel()
            recomposerJob.cancel()
        }
    }

    private class UnitApplier : AbstractApplier<Unit>(Unit) {
        override fun insertBottomUp(
            index: Int,
            instance: Unit,
        ) = Unit

        override fun insertTopDown(
            index: Int,
            instance: Unit,
        ) = Unit

        override fun move(
            from: Int,
            to: Int,
            count: Int,
        ) = Unit

        override fun remove(
            index: Int,
            count: Int,
        ) = Unit

        override fun onClear() = Unit
    }

    private class ManualFrameClock : MonotonicFrameClock {
        private val waiters = mutableListOf<(Long) -> Unit>()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                val callback: (Long) -> Unit = { nanos ->
                    if (cont.isActive) {
                        cont.resumeWith(runCatching { onFrame(nanos) })
                    }
                }
                waiters.add(callback)
                cont.invokeOnCancellation { waiters.remove(callback) }
            }

        fun sendFrame(frameTimeNanos: Long) {
            val current = waiters.toList()
            waiters.clear()
            current.forEach { it(frameTimeNanos) }
        }
    }
}
