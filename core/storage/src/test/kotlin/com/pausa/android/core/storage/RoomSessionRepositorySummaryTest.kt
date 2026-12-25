package com.pausa.android.core.storage

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.Word
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RoomSessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomSessionRepositorySummaryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val selectQueryCount = AtomicInteger(0)
    private lateinit var countingCipher: CountingPayloadCipher
    private lateinit var database: PausaDatabase
    private lateinit var repository: RoomSessionRepository

    private val fixedClock = Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        selectQueryCount.set(0)
        countingCipher = CountingPayloadCipher(InMemoryAesGcmCipher())
        val directExecutor = Executor { runnable -> runnable.run() }
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    PausaDatabase::class.java,
                ).allowMainThreadQueries()
                .setQueryCallback(
                    { sqlQuery, _ ->
                        val trimmed = sqlQuery.trimStart()
                        if (trimmed.startsWith("SELECT", ignoreCase = true) &&
                            !trimmed.contains("room_table_modification_log", ignoreCase = true) &&
                            !trimmed.contains("room_master_table", ignoreCase = true) &&
                            !trimmed.contains("sqlite_master", ignoreCase = true)
                        ) {
                            selectQueryCount.incrementAndGet()
                        }
                    },
                    directExecutor,
                ).build()
        val audioStore = EncryptedPcmFileStore(File(tmp.root, "audio"), countingCipher)
        var idCounter = 0
        repository =
            RoomSessionRepository(
                database = database,
                audioStore = audioStore,
                cipher = countingCipher,
                clock = fixedClock,
                idFactory = { "gen-${++idCounter}" },
            )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `observeSummaries nunca chama PayloadCipher decrypt`() =
        runBlocking {
            commitSessionWithWords(
                id = "s-encrypted",
                createdAtUtcMs = 1_766_000_000_000L,
                wordCount = 50,
                wpmGlobal = 142.0,
                pauseMedianMs = 710.0,
            )

            countingCipher.reset()
            selectQueryCount.set(0)

            val summaries = repository.observeSummaries().first()

            assertEquals(1, summaries.size)
            assertEquals(0, countingCipher.decryptCalls.get())
            assertEquals(1, selectQueryCount.get())
            assertEquals(142.0, summaries.single().wpmGlobal!!, 0.001)
            assertEquals(710.0, summaries.single().pauseMedianMs!!, 0.001)
        }

    @Test
    fun `observeSummaries filtra PENDING_DELETE, trata UNAVAILABLE, acustico e reage a updateTranscriptRevision`() =
        runBlocking {
            // 1. Sessão normal com WPM e pausa
            commitSessionWithWords(
                id = "s-normal",
                createdAtUtcMs = 1_766_000_001_000L,
                wordCount = 10,
                wpmGlobal = 135.0,
                pauseMedianMs = 650.0,
            )

            // 2. Sessão com WPM UNAVAILABLE e pausa válida
            repository.commit(
                session =
                    makeSession(
                        id = "s-unavail",
                        createdAtUtcMs = 1_766_000_002_000L,
                        isAcousticOnly = false,
                    ),
                report =
                    AnalysisReport(
                        sessionId = "s-unavail",
                        metricsVersion = "1.0.0",
                        speechMs = 90_000L,
                        qualityState = QualityState.GOOD,
                        metrics =
                            listOf(
                                MetricResult(
                                    key = MetricKey.WPM_GLOBAL,
                                    value = null,
                                    unit = "words/min",
                                    coverage = null,
                                    state = MetricState.UNAVAILABLE,
                                    reason = "NO_WORDS",
                                ),
                                MetricResult(
                                    key = MetricKey.PAUSE_MEDIAN_MS,
                                    value = 820.0,
                                    unit = "ms",
                                    coverage = 1.0,
                                    state = MetricState.MEASURED,
                                ),
                            ),
                        fillers = emptyList(),
                        speechIntervals = emptyList(),
                    ),
            )

            // 3. Sessão só acústica sem métricas
            repository.commit(
                session =
                    makeSession(
                        id = "s-acoustic",
                        createdAtUtcMs = 1_766_000_003_000L,
                        isAcousticOnly = true,
                    ),
                report = null,
            )

            // 4. Sessão PENDING_DELETE (não deve aparecer)
            repository.commit(
                session =
                    makeSession(
                        id = "s-pending",
                        createdAtUtcMs = 1_766_000_004_000L,
                        status = SessionStatus.PENDING_DELETE,
                    ),
                report = null,
            )

            val initial = repository.observeSummaries().first()
            assertEquals(listOf("s-acoustic", "s-unavail", "s-normal"), initial.map { it.session.id })

            val acousticSummary = initial[0]
            assertNull(acousticSummary.wpmGlobal)
            assertNull(acousticSummary.pauseMedianMs)

            val unavailSummary = initial[1]
            assertNull(unavailSummary.wpmGlobal)
            assertEquals(820.0, unavailSummary.pauseMedianMs!!, 0.001)

            val normalSummary = initial[2]
            assertEquals(135.0, normalSummary.wpmGlobal!!, 0.001)
            assertEquals(650.0, normalSummary.pauseMedianMs!!, 0.001)
            assertEquals(1, normalSummary.session.revision)

            // Reatividade: atualizar a revisão de transcrição deve emitir automaticamente os valores da revisão 2
            val emissions = mutableListOf<List<SessionSummary>>()
            val collectorJob =
                launch(Dispatchers.IO) {
                    repository.observeSummaries().collect { list ->
                        synchronized(emissions) { emissions.add(list) }
                    }
                }
            try {
                repository.observeSummaries().first()

                repository.updateTranscriptRevision(
                    sessionId = "s-normal",
                    editedText = "texto revisado pelo usuario",
                    fillers = emptyList(),
                    recalculatedReport =
                        AnalysisReport(
                            sessionId = "s-normal",
                            metricsVersion = "1.0.0",
                            speechMs = 115_000L,
                            qualityState = QualityState.GOOD,
                            metrics =
                                listOf(
                                    MetricResult(
                                        key = MetricKey.WPM_GLOBAL,
                                        value = 158.5,
                                        unit = "words/min",
                                        coverage = 0.99,
                                        state = MetricState.ESTIMATED,
                                    ),
                                    MetricResult(
                                        key = MetricKey.PAUSE_MEDIAN_MS,
                                        value = 540.0,
                                        unit = "ms",
                                        coverage = 1.0,
                                        state = MetricState.MEASURED,
                                    ),
                                ),
                            fillers = emptyList(),
                            speechIntervals = emptyList(),
                        ),
                )

                val updated =
                    repository.observeSummaries().first { list ->
                        list.firstOrNull { it.session.id == "s-normal" }?.session?.revision == 2
                    }
                val updatedNormal = updated.first { it.session.id == "s-normal" }
                assertEquals(2, updatedNormal.session.revision)
                assertEquals(158.5, updatedNormal.wpmGlobal!!, 0.001)
                assertEquals(540.0, updatedNormal.pauseMedianMs!!, 0.001)
            } finally {
                collectorJob.cancel()
            }
        }

    @Test
    fun `benchmark 50 sessoes com 500 palavras criptografadas compara legado vs observeSummaries`() =
        runBlocking {
            val sessionCount = 50
            val wordsPerSession = 500
            val baseUtcMs = 1_766_000_000_000L

            for (i in 0 until sessionCount) {
                commitSessionWithWords(
                    id = "bench-session-${i.toString().padStart(2, '0')}",
                    createdAtUtcMs = baseUtcMs + i * 60_000L,
                    wordCount = wordsPerSession,
                    wpmGlobal = 120.0 + i,
                    pauseMedianMs = 500.0 + i * 10.0,
                )
            }

            // Baseline: observeAll() + observe(id).first() por sessão + busca duplicada da última sessão
            countingCipher.reset()
            selectQueryCount.set(0)
            var legacySummaries: List<SessionSummary> = emptyList()
            var legacyLatestId: String? = null
            val baselineNs =
                measureNanoTime {
                    val sessions = repository.observeAll().first()
                    legacySummaries =
                        sessions.map { session ->
                            val detail = repository.observe(session.id).first()
                            val wpm =
                                detail
                                    ?.metrics
                                    ?.firstOrNull { it.key == MetricKey.WPM_GLOBAL && it.state != MetricState.UNAVAILABLE }
                                    ?.value
                            val pause =
                                detail
                                    ?.metrics
                                    ?.firstOrNull { it.key == MetricKey.PAUSE_MEDIAN_MS && it.state != MetricState.UNAVAILABLE }
                                    ?.value
                            SessionSummary(session = session, wpmGlobal = wpm, pauseMedianMs = pause)
                        }
                    val latest = sessions.maxByOrNull { it.createdAtUtcMs }
                    legacyLatestId =
                        latest?.let {
                            repository
                                .observe(it.id)
                                .first()
                                ?.session
                                ?.id
                        }
                }
            val baselineQueries = selectQueryCount.get()
            val baselineDecrypts = countingCipher.decryptCalls.get()
            val baselineMs = baselineNs / 1_000_000.0

            // Pós-otimização: observeSummaries().first() em uma única query SQL
            countingCipher.reset()
            selectQueryCount.set(0)
            var projectedSummaries: List<SessionSummary> = emptyList()
            val optimizedNs =
                measureNanoTime {
                    projectedSummaries = repository.observeSummaries().first()
                }
            val optimizedQueries = selectQueryCount.get()
            val optimizedDecrypts = countingCipher.decryptCalls.get()
            val optimizedMs = optimizedNs / 1_000_000.0

            println(
                "BENCHMARK (50 sessions x 500 words): " +
                    "baseline=[queries=$baselineQueries, decrypts=$baselineDecrypts, ms=${"%.2f".format(baselineMs)}] " +
                    "vs optimized=[queries=$optimizedQueries, decrypts=$optimizedDecrypts, ms=${"%.2f".format(optimizedMs)}]",
            )

            assertEquals(legacySummaries, projectedSummaries)
            assertEquals(legacyLatestId, projectedSummaries.maxByOrNull { it.session.createdAtUtcMs }?.session?.id)
            assertEquals((sessionCount + 1) * (1 + wordsPerSession), baselineDecrypts)
            assertTrue("Expected baseline to run many SELECT queries, was $baselineQueries", baselineQueries >= 400)
            assertEquals(1, optimizedQueries)
            assertEquals(0, optimizedDecrypts)
            assertTrue(
                "Expected optimized latency (${"%.2f".format(optimizedMs)}ms) < baseline (${"%.2f".format(baselineMs)}ms)",
                optimizedNs < baselineNs,
            )
        }

    private suspend fun commitSessionWithWords(
        id: String,
        createdAtUtcMs: Long,
        wordCount: Int,
        wpmGlobal: Double,
        pauseMedianMs: Double,
    ) {
        val session = makeSession(id = id, createdAtUtcMs = createdAtUtcMs)
        val words =
            List(wordCount) { idx ->
                Word(
                    text = "palavra$idx",
                    startMs = idx * 300L,
                    endMs = idx * 300L + 200L,
                    confidence = 0.95f,
                    timestampQuality = TimestampQuality.EXACT,
                )
            }
        val transcript =
            TranscriptRevision(
                id = "tr-$id-1",
                sessionId = id,
                revision = 1,
                origin = TranscriptOrigin.ASR_AUTO,
                rawText = words.joinToString(" ") { it.text },
                modelId = "whisper-base-q5",
                createdAtUtcMs = createdAtUtcMs,
                words = words,
            )
        val report =
            AnalysisReport(
                sessionId = id,
                metricsVersion = "1.0.0",
                speechMs = 120_000L,
                qualityState = QualityState.GOOD,
                metrics =
                    listOf(
                        MetricResult(MetricKey.WPM_GLOBAL, wpmGlobal, "words/min", 0.95, MetricState.ESTIMATED),
                        MetricResult(MetricKey.PAUSE_MEDIAN_MS, pauseMedianMs, "ms", 1.0, MetricState.MEASURED),
                    ),
                fillers = emptyList(),
                speechIntervals = emptyList(),
            )
        repository.commit(session = session, report = report, transcript = transcript)
    }

    private fun makeSession(
        id: String,
        createdAtUtcMs: Long,
        status: SessionStatus = SessionStatus.SAVED,
        isAcousticOnly: Boolean = false,
    ): Session =
        Session(
            id = id,
            createdAtUtcMs = createdAtUtcMs,
            mode = SessionMode.FREE_SPEECH,
            durationActiveMs = 180_000L,
            speechMs = 120_000L,
            status = status,
            modelId = if (isAcousticOnly) null else "whisper-base-q5",
            metricsVersion = "1.0.0",
            qualityState = QualityState.GOOD,
            revision = 1,
            isAcousticOnly = isAcousticOnly,
        )

    private class CountingPayloadCipher(
        private val delegate: PayloadCipher,
    ) : PayloadCipher {
        val encryptCalls = AtomicInteger(0)
        val decryptCalls = AtomicInteger(0)

        override fun encrypt(plaintext: ByteArray): ByteArray {
            encryptCalls.incrementAndGet()
            return delegate.encrypt(plaintext)
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptCalls.incrementAndGet()
            return delegate.decrypt(ciphertext)
        }

        fun reset() {
            encryptCalls.set(0)
            decryptCalls.set(0)
        }
    }
}
