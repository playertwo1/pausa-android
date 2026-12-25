package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.port.Coach

/**
 * Treinador determinístico baseado em regras (SPEC §5.5).
 *
 * Prioridade:
 * 1. Qualidade insuficiente / silêncio / clipping / ruído
 * 2. Métricas textuais ausentes (modo acústico)
 * 3. Meta escolhida pelo usuário ([TrainingGoal])
 * 4. Maior desvio consistente (muletas ou ritmo/pausas)
 *
 * Emite exatamente uma ação concreta por sessão, ancorada em evidência e sem linguagem punitiva.
 */
class RuleBasedCoach : Coach {
    override suspend fun suggest(
        report: AnalysisReport,
        goal: TrainingGoal?,
    ): CoachTip? {
        val metricByKey = report.metrics.associateBy { it.key }
        val clippingRatio = metricByKey[MetricKey.CLIPPING_RATIO]?.value ?: 0.0

        // 1. Qualidade / silêncio / clipping
        if (report.qualityState == QualityState.SILENT) {
            return tip(
                sessionId = report.sessionId,
                text = "Não detectamos fala nesta gravação. Confira o microfone e faça um teste curto antes de repetir.",
                exercise = "Grave 20 segundos em local silencioso, falando no seu volume habitual.",
                evidence = "{}",
            )
        }
        if (clippingRatio > CLIPPING_WARNING_THRESHOLD) {
            return tip(
                sessionId = report.sessionId,
                text = "Parte do áudio saturou o microfone (clipping detectado). Afastar um pouco o aparelho ajuda a preservar a medição.",
                exercise = "Repita um trecho curto mantendo o celular a cerca de um palmo e ouça o nível.",
                evidence = "{}",
            )
        }
        if (report.qualityState == QualityState.INSUFFICIENT) {
            return tip(
                sessionId = report.sessionId,
                text = "A amostra ficou curta para comparar ritmo e muletas com segurança.",
                exercise = "Faça uma nova tentativa com pelo menos 30 segundos contínuos de fala.",
                evidence = "{}",
            )
        }
        if (report.qualityState == QualityState.DEGRADED || report.qualityState == QualityState.NOISY) {
            return tip(
                sessionId = report.sessionId,
                text = "A qualidade do áudio desta sessão oscilou. Ouça um trecho antes de se basear nas estimativas.",
                exercise = "Repita o ensaio em ambiente mais calmo ou com o microfone mais próximo.",
                evidence = "{}",
            )
        }

        // 2. Métricas textuais ausentes (sessão acústica ou falha ASR)
        val wpmGlobal = metricByKey[MetricKey.WPM_GLOBAL]
        if (wpmGlobal == null || wpmGlobal.state == MetricState.UNAVAILABLE || wpmGlobal.value == null) {
            val pauseCount = metricByKey[MetricKey.PAUSE_COUNT]?.value?.toInt()
            val detail =
                if (pauseCount != null && pauseCount > 0) {
                    "Foram identificadas $pauseCount pausas internas."
                } else {
                    "Não há texto disponível para esta sessão."
                }
            return tip(
                sessionId = report.sessionId,
                text = "$detail Ouça a gravação e observe onde uma pausa curta ajuda a organizar a ideia.",
                exercise = "Reproduza o primeiro trecho e marque mentalmente onde respirar antes de concluir.",
                evidence = "{\"reason\":\"${wpmGlobal?.reason ?: "NO_TRANSCRIPT"}\"}",
            )
        }

        // 3. Meta escolhida pelo usuário
        if (goal != null) {
            val goalMetric = metricByKey[goal.metricKey]
            val goalValue = goalMetric?.value
            if (goalMetric != null && goalMetric.state != MetricState.UNAVAILABLE && goalValue != null) {
                val belowMin = goal.targetMin != null && goalValue < goal.targetMin!!
                val aboveMax = goal.targetMax != null && goalValue > goal.targetMax!!
                if (belowMin || aboveMax) {
                    val direction = if (aboveMax) "acima" else "abaixo"
                    return tip(
                        sessionId = report.sessionId,
                        text = "Sua métrica de treino (${goal.label}) ficou $direction da faixa escolhida. Use este resultado como referência para o próximo ensaio.",
                        exercise = "Ouça um trecho curto e repita o mesmo tema buscando aproximar-se da sua meta.",
                        evidence = "{\"goalId\":\"${goal.id}\",\"metric\":\"${goal.metricKey}\",\"value\":$goalValue}",
                    )
                }
            }
        }

        // 4. Maior desvio consistente: muletas primeiro se frequentes
        val activeFillers = report.fillers.filter { it.state != FillerState.REJECTED }
        val fillerPerMin = metricByKey[MetricKey.FILLER_PER_MIN]?.value ?: 0.0
        if (activeFillers.size >= 3 && fillerPerMin >= 1.5) {
            val topGroup = activeFillers.groupBy { it.label }.maxByOrNull { it.value.size }
            if (topGroup != null) {
                val label = topGroup.key
                val count = topGroup.value.size
                val timed = topGroup.value.filter { it.startMs != null }
                val locationText =
                    if (timed.isNotEmpty()) {
                        val startMs = timed.minOf { it.startMs!! }
                        val endMs = timed.maxOf { it.endMs ?: it.startMs!! }
                        "Neste trecho aproximado (${formatTime(startMs)}–${formatTime(endMs)}), "
                    } else {
                        ""
                    }
                val startRef = timed.minOfOrNull { it.startMs!! }
                val endRef = timed.maxOfOrNull { it.endMs ?: it.startMs!! }
                val referencedFillers = if (timed.isNotEmpty()) timed else topGroup.value
                val fillerIdsJson = referencedFillers.joinToString(",") { "\"${escapeJson(it.id)}\"" }
                return tip(
                    sessionId = report.sessionId,
                    text = "${locationText}o termo \"$label\" apareceu $count vezes como candidato. Escute o trecho e experimente uma pausa breve antes de retomar.",
                    exercise = "Repita o trecho substituindo \"$label\" por uma pausa silenciosa de um segundo.",
                    evidence = "{\"fillerIds\":[$fillerIdsJson],\"label\":\"${escapeJson(label)}\",\"count\":$count,\"startMs\":${startRef ?: "null"},\"endMs\":${endRef ?: "null"}}",
                )
            }
        }

        // Desvio de ritmo (faixa ilustrativa 120–160 WPM, não normativa)
        val wpmValue = wpmGlobal.value!!
        if (wpmValue > ILLUSTRATIVE_WPM_MAX) {
            return tip(
                sessionId = report.sessionId,
                text = "Seu ritmo médio ficou acelerado em relação à referência inicial ($ILLUSTRATIVE_WPM_MIN–$ILLUSTRATIVE_WPM_MAX WPM).",
                exercise = "Faça uma nova tentativa inserindo uma pausa breve ao final de cada ideia principal.",
                evidence = "{\"metric\":\"WPM_GLOBAL\",\"value\":$wpmValue}",
            )
        }
        if (wpmValue < ILLUSTRATIVE_WPM_MIN) {
            return tip(
                sessionId = report.sessionId,
                text = "Seu ritmo médio ficou mais pausado que a referência inicial ($ILLUSTRATIVE_WPM_MIN–$ILLUSTRATIVE_WPM_MAX WPM). Isso pode funcionar bem se for intencional.",
                exercise = "Ouça um trecho e verifique se as pausas ajudam a clareza da sua mensagem.",
                evidence = "{\"metric\":\"WPM_GLOBAL\",\"value\":$wpmValue}",
            )
        }

        // Fallback neutro ancorado no treino realizado
        return tip(
            sessionId = report.sessionId,
            text = "Ritmo próximo da faixa de referência e sem excesso de candidatos. Ouça um trecho para escolher seu próximo foco.",
            exercise = "Repita o ensaio por mais 60 segundos mantendo a mesma clareza na abertura.",
            evidence = "{\"metric\":\"WPM_GLOBAL\",\"value\":$wpmValue}",
        )
    }

    private fun tip(
        sessionId: String,
        text: String,
        exercise: String,
        evidence: String,
    ): CoachTip =
        CoachTip(
            id = "$sessionId-tip-1",
            sessionId = sessionId,
            ruleVersion = RULE_VERSION,
            text = text,
            exercise = exercise,
            evidenceRefsJson = evidence,
            createdAtUtcMs = 0L,
        )

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d".format(minutes, seconds)
    }

    private fun escapeJson(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        const val RULE_VERSION = "1.0.0"
        const val CLIPPING_WARNING_THRESHOLD = 0.01
        const val ILLUSTRATIVE_WPM_MIN = 120
        const val ILLUSTRATIVE_WPM_MAX = 160
    }
}
