package com.pausa.android.feature.report

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewPlaybackRecompositionTest {
    @Test
    fun computePlaybackProgress_clampsAndNormalizesWithinWindow() {
        val window =
            PlaybackWindow(
                startMs = 10_000L,
                endMs = 16_000L,
                focusStartMs = 12_000L,
                focusEndMs = 14_000L,
            )

        assertEquals(0f, computePlaybackProgress(8_000L, window), 0.0001f)
        assertEquals(0f, computePlaybackProgress(10_000L, window), 0.0001f)
        assertEquals(0.5f, computePlaybackProgress(13_000L, window), 0.0001f)
        assertEquals(1f, computePlaybackProgress(16_000L, window), 0.0001f)
        assertEquals(1f, computePlaybackProgress(20_000L, window), 0.0001f)

        val zeroWindow = PlaybackWindow(5_000L, 5_000L, 5_000L, 5_000L)
        assertEquals(0f, computePlaybackProgress(5_000L, zeroWindow), 0.0001f)
    }

    @Test
    fun leafPlaybackProgressCollector_causesZeroParentFillerAndEditorRecompositionsAcross30Ticks() =
        runTest {
            val window =
                PlaybackWindow(
                    startMs = 0L,
                    endMs = 6_000L,
                    focusStartMs = 2_000L,
                    focusEndMs = 4_000L,
                )

            // Baseline (before): collecting currentPositionMs at screen level recomposes parent, filler rows, and editor.
            val baselinePositionFlow = MutableStateFlow(0L)
            var baselineScreenCompositions = 0
            var baselineFillerRowCompositions = 0
            var baselineEditorCompositions = 0

            runComposeSession(
                content = {
                    val positionMs by baselinePositionFlow.collectAsState()
                    val progress = computePlaybackProgress(positionMs, window)
                    SideEffect {
                        check(progress in 0f..1f)
                        baselineScreenCompositions++
                    }
                    SiblingScope { baselineFillerRowCompositions++ }
                    SiblingScope { baselineEditorCompositions++ }
                },
                action = {
                    for (tick in 1..30) {
                        baselinePositionFlow.value = tick * 200L
                        pumpComposition()
                    }
                },
            )

            assertEquals(31, baselineScreenCompositions)
            assertEquals(31, baselineFillerRowCompositions)
            assertEquals(31, baselineEditorCompositions)

            // After: passing StateFlow<Long> down to a leaf progress scope isolates 31.25 Hz ticks.
            val scopedPositionFlow = MutableStateFlow(0L)
            var scopedScreenCompositions = 0
            var scopedFillerRowCompositions = 0
            var scopedEditorCompositions = 0
            val observedProgress = mutableListOf<Float>()

            runComposeSession(
                content = {
                    SideEffect { scopedScreenCompositions++ }
                    IsolatedProgressLeaf(
                        window = window,
                        playbackPositionMsFlow = scopedPositionFlow,
                        onProgressRead = { observedProgress.add(it) },
                    )
                    SiblingScope { scopedFillerRowCompositions++ }
                    SiblingScope { scopedEditorCompositions++ }
                },
                action = {
                    for (tick in 1..30) {
                        scopedPositionFlow.value = tick * 200L
                        pumpComposition()
                    }
                },
            )

            assertEquals(
                "ReviewScreen parent must not recompose on 30 playback ticks",
                1,
                scopedScreenCompositions,
            )
            assertEquals(
                "SelectableFillerRow must not recompose on 30 playback ticks",
                1,
                scopedFillerRowCompositions,
            )
            assertEquals(
                "OutlinedTextField editor must not recompose on 30 playback ticks",
                1,
                scopedEditorCompositions,
            )
            assertEquals(31, observedProgress.size)
            assertEquals(0f, observedProgress.first(), 0.0001f)
            assertEquals(1f, observedProgress.last(), 0.0001f)
        }

    @Composable
    private fun IsolatedProgressLeaf(
        window: PlaybackWindow,
        playbackPositionMsFlow: StateFlow<Long>,
        onProgressRead: (Float) -> Unit,
    ) {
        val positionMs by playbackPositionMsFlow.collectAsState()
        val progress = computePlaybackProgress(positionMs, window)
        SideEffect { onProgressRead(progress) }
    }

    @Composable
    private fun SiblingScope(onCompose: () -> Unit) {
        SideEffect { onCompose() }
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
