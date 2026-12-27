package com.pausa.android.core.storage.export

import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.port.SessionExporter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Gera o resumo JSON versionado (SPEC §6.2, AC09).
 *
 * - Schema v1 com `schemaVersion`, `eventId` (UUID), `type = "pausa.session.completed"` e `occurredAt` UTC ISO-8601.
 * - Áudio nunca entra. Transcrição só com `includeTranscript = true`.
 * - Campos fixos: nenhum segredo, caminho de arquivo, id de áudio ou de revisão, nem tópico/meta do usuário.
 * - Falha se o JSON em UTF-8 passar de 64 KB. Com transcrição longa a exportação pode ser recusada.
 */
class JsonSessionExporter(
    private val clock: Clock = Clock.systemUTC(),
    private val eventIdFactory: () -> String = { UUID.randomUUID().toString() },
) : SessionExporter {
    override fun exportSummaryJson(
        detail: SessionDetail,
        includeTranscript: Boolean,
    ): String {
        val eventId = eventIdFactory()
        UUID.fromString(eventId) // lança se o gerador não produzir UUID

        val summary =
            buildJsonObject {
                put("schemaVersion", SCHEMA_VERSION)
                put("eventId", eventId)
                put("type", EVENT_TYPE)
                put("occurredAt", OCCURRED_AT_FORMAT.format(clock.instant()))
                putJsonObject("session") {
                    val session = detail.session
                    put("id", session.id)
                    put("mode", session.mode.name)
                    put("durationActiveMs", session.durationActiveMs)
                    put("language", session.language)
                    put("modelId", session.modelId)
                    put("metricsVersion", session.metricsVersion)
                    putJsonArray("metrics") {
                        detail.metrics.sortedBy { it.key.ordinal }.forEach { add(metricJson(it)) }
                    }
                    if (includeTranscript) {
                        detail.latestTranscript?.let { transcript ->
                            putJsonObject("transcript") {
                                put("revision", transcript.revision)
                                put("origin", transcript.origin.name)
                                put("text", transcript.rawText)
                            }
                        }
                    }
                }
            }

        val json = summary.toString()
        val size = json.toByteArray(Charsets.UTF_8).size
        require(size <= MAX_SUMMARY_BYTES) { "resumo excede 64 KB ($size bytes)" }
        return json
    }

    private fun metricJson(metric: MetricResult): JsonObject =
        buildJsonObject {
            put("key", metric.key.name)
            put("value", metric.value)
            put("unit", metric.unit)
            put("state", metric.state.name)
            metric.reason?.let { put("reason", it) }
        }

    companion object {
        const val SCHEMA_VERSION = 1
        const val EVENT_TYPE = "pausa.session.completed"
        const val MAX_SUMMARY_BYTES = 65_536

        private val OCCURRED_AT_FORMAT = DateTimeFormatter.ISO_INSTANT
    }
}
