package com.pausa.android.core.storage

import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.InputType
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.storage.export.JsonSessionExporter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class JsonSessionExporterTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-22T20:00:00Z"), ZoneOffset.UTC)
    private val eventId = "a4a7207e-2468-4f9b-8599-468bb580fa1a"
    private val exporter = JsonSessionExporter(clock = clock) { eventId }

    private fun detail(
        transcript: TranscriptRevision? = transcript("Olha, é, tipo, a gente vai começar"),
        metrics: List<MetricResult> = defaultMetrics(),
    ) = SessionDetail(
        session =
            Session(
                id = "df3a6a86-a4a4-4dad-b87b-a5ba222ff223",
                createdAtUtcMs = 1_766_433_600_000L,
                mode = SessionMode.FREE_SPEECH,
                durationActiveMs = 180_000L,
                speechMs = 150_000L,
                status = SessionStatus.SAVED,
                inputType = InputType.MICROPHONE,
                language = "pt-BR",
                modelId = "local-model-example",
                metricsVersion = "1.0.0",
                qualityState = QualityState.GOOD,
                audioId = "audio-interno-123",
                revision = 2,
                retentionUntilUtcMs = null,
            ),
        audioAsset =
            AudioAsset(
                id = "audio-interno-123",
                privateRelativePath = "7c1f0c2e-0000-4000-8000-000000000000.pcme",
                codec = "PCM_S16LE",
                sampleRate = 16_000,
                channels = 1,
                numSamples = 2_880_000L,
                encrypted = true,
                sizeBytes = 5_760_000L,
                status = "READY",
            ),
        segments = emptyList(),
        latestTranscript = transcript,
        speechIntervals = emptyList(),
        metrics = metrics,
        fillers = emptyList(),
        tip = null,
    )

    private fun defaultMetrics() =
        listOf(
            MetricResult(MetricKey.WPM_GLOBAL, 80.0, "words/min", 0.9, MetricState.ESTIMATED),
            MetricResult(MetricKey.FILLER_CANDIDATES, 6.0, "count", 1.0, MetricState.ESTIMATED),
            MetricResult(
                key = MetricKey.PAUSE_P90_MS,
                value = null,
                unit = "ms",
                coverage = null,
                state = MetricState.UNAVAILABLE,
                reason = "NOT_IMPLEMENTED",
            ),
        )

    private fun transcript(text: String) =
        TranscriptRevision(
            id = "transcript-interno",
            sessionId = "df3a6a86-a4a4-4dad-b87b-a5ba222ff223",
            revision = 2,
            origin = TranscriptOrigin.USER_EDITED,
            rawText = text,
            modelId = "local-model-example",
            createdAtUtcMs = 1_766_433_600_000L,
        )

    private fun parse(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    @Test
    fun `schema v1 tem exatamente os campos do SPEC 6_2`() {
        val root = parse(exporter.exportSummaryJson(detail()))

        assertEquals(setOf("schemaVersion", "eventId", "type", "occurredAt", "session"), root.keys)
        assertEquals(1, root.getValue("schemaVersion").jsonPrimitive.int)
        assertEquals("pausa.session.completed", root.getValue("type").jsonPrimitive.content)
        assertEquals(eventId, root.getValue("eventId").jsonPrimitive.content)
    }

    @Test
    fun `occurredAt e UTC ISO-8601 com sufixo Z`() {
        val root = parse(exporter.exportSummaryJson(detail()))

        assertEquals("2026-12-22T20:00:00Z", root.getValue("occurredAt").jsonPrimitive.content)
    }

    @Test
    fun `objeto session tem apenas campos do contrato e metricas`() {
        val session = parse(exporter.exportSummaryJson(detail())).getValue("session").jsonObject

        assertEquals(
            setOf("id", "mode", "durationActiveMs", "language", "modelId", "metricsVersion", "metrics"),
            session.keys,
        )
        assertEquals("FREE_SPEECH", session.getValue("mode").jsonPrimitive.content)
        assertEquals(
            180_000L,
            session
                .getValue("durationActiveMs")
                .jsonPrimitive.content
                .toLong(),
        )
        assertEquals("pt-BR", session.getValue("language").jsonPrimitive.content)
        assertEquals("1.0.0", session.getValue("metricsVersion").jsonPrimitive.content)
        assertEquals(3, session.getValue("metrics").jsonArray.size)
    }

    @Test
    fun `metrica UNAVAILABLE sai com value null e reason`() {
        val metrics =
            parse(exporter.exportSummaryJson(detail()))
                .getValue("session")
                .jsonObject
                .getValue("metrics")
                .jsonArray
        val unavailable =
            metrics.map { it.jsonObject }.single {
                it.getValue("state").jsonPrimitive.content ==
                    "UNAVAILABLE"
            }

        assertEquals(JsonNull, unavailable.getValue("value"))
        assertEquals("NOT_IMPLEMENTED", unavailable.getValue("reason").jsonPrimitive.content)
        assertEquals("PAUSE_P90_MS", unavailable.getValue("key").jsonPrimitive.content)
    }

    @Test
    fun `metricas medidas trazem valor numerico e sem reason`() {
        val metrics =
            parse(exporter.exportSummaryJson(detail()))
                .getValue("session")
                .jsonObject
                .getValue("metrics")
                .jsonArray
        val wpm = metrics.map { it.jsonObject }.single { it.getValue("key").jsonPrimitive.content == "WPM_GLOBAL" }

        assertEquals(80.0, wpm.getValue("value").jsonPrimitive.double, 0.0)
        assertEquals("words/min", wpm.getValue("unit").jsonPrimitive.content)
        assertFalse(wpm.containsKey("reason"))
    }

    @Test
    fun `transcricao nao entra por padrao mesmo quando existe`() {
        val text = exporter.exportSummaryJson(detail())

        assertFalse(parse(text).getValue("session").jsonObject.containsKey("transcript"))
        assertFalse(text.contains("começar"))
    }

    @Test
    fun `transcricao entra somente com opt-in e preserva acentos em UTF-8`() {
        val text = exporter.exportSummaryJson(detail(), includeTranscript = true)

        val transcript =
            parse(text)
                .getValue("session")
                .jsonObject
                .getValue("transcript")
                .jsonObject
        assertEquals("Olha, é, tipo, a gente vai começar", transcript.getValue("text").jsonPrimitive.content)
        assertEquals("USER_EDITED", transcript.getValue("origin").jsonPrimitive.content)
        assertEquals(2, transcript.getValue("revision").jsonPrimitive.int)
    }

    @Test
    fun `opt-in sem transcricao disponivel nao cria campo`() {
        val session =
            parse(exporter.exportSummaryJson(detail(transcript = null), includeTranscript = true))
                .getValue("session")
                .jsonObject

        assertFalse(session.containsKey("transcript"))
    }

    @Test
    fun `resumo nao contem audio, caminho privado nem ids internos de revisao ou audio`() {
        val text = exporter.exportSummaryJson(detail(), includeTranscript = false)

        assertFalse(text.contains("privateRelativePath"))
        assertFalse(text.contains("pcme"))
        assertFalse(text.contains("audio-interno-123"))
        assertFalse(text.contains("transcript-interno"))
        assertFalse(text.contains("topic"))
        assertFalse(text.contains("goalId"))
    }

    @Test
    fun `resumo com metricas tipicas fica bem abaixo de 64 KB`() {
        val text = exporter.exportSummaryJson(detail())

        assertTrue(text.toByteArray(Charsets.UTF_8).size <= JsonSessionExporter.MAX_SUMMARY_BYTES)
    }

    @Test
    fun `transcricao que estoura 64 KB e recusada em vez de truncada`() {
        val huge = "palavra ".repeat(20_000)

        assertThrows(IllegalArgumentException::class.java) {
            exporter.exportSummaryJson(detail(transcript(huge)), includeTranscript = true)
        }
    }

    @Test
    fun `eventId que nao e UUID e recusado`() {
        val invalid = JsonSessionExporter(clock = clock) { "nao-e-uuid" }

        assertThrows(IllegalArgumentException::class.java) { invalid.exportSummaryJson(detail()) }
    }

    @Test
    fun `campo reason ausente em metrica sem motivo nao aparece como null`() {
        val metrics = listOf(MetricResult(MetricKey.RMS_DBFS, -20.0, "dBFS", null, MetricState.MEASURED))
        val json =
            parse(exporter.exportSummaryJson(detail(metrics = metrics)))
                .getValue("session")
                .jsonObject
                .getValue("metrics")
                .jsonArray
                .first()
                .jsonObject

        assertNull(json["reason"])
        assertEquals("RMS_DBFS", json.getValue("key").jsonPrimitive.contentOrNull)
    }
}
