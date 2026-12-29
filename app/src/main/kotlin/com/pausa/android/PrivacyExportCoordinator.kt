package com.pausa.android

import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.feature.settings.ExportSessionOption
import com.pausa.android.feature.settings.ExportSummaryMetadata
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal class PrivacyExportCoordinator(
    private val scope: CoroutineScope,
    private val sessionRepository: SessionRepository,
    private val goalRepository: GoalRepository,
    private val sessionExporter: SessionExporter,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val _privacyExportState = MutableStateFlow(PrivacyExportState())
    val privacyExportState: StateFlow<PrivacyExportState> = _privacyExportState.asStateFlow()

    fun refreshAvailableSessions() {
        scope.launch(ioDispatcher) {
            val sessions =
                runCatching {
                    sessionRepository
                        .observeAll()
                        .first()
                        .sortedByDescending { it.createdAtUtcMs }
                }.getOrDefault(emptyList())

            val options =
                sessions.map { session ->
                    ExportSessionOption(
                        sessionId = session.id,
                        modeLabel = formatSessionModePtBr(session.mode),
                        dateLabel = formatExportDatePtBr(session.createdAtUtcMs),
                        durationLabel = formatDurationMsMmSs(session.durationActiveMs),
                        modelDisplayName = formatModelDisplayName(session.modelId),
                        isAcousticOnly = session.isAcousticOnly,
                    )
                }

            _privacyExportState.update { current ->
                val keptSelection =
                    current.selectedSessionId?.takeIf { selectedId ->
                        options.any { it.sessionId == selectedId }
                    }
                current.copy(
                    availableSessions = options,
                    selectedSessionId = keptSelection ?: options.firstOrNull()?.sessionId,
                )
            }
        }
    }

    fun selectSession(sessionId: String) {
        _privacyExportState.update { current ->
            if (current.selectedSessionId == sessionId) {
                current
            } else {
                current.copy(
                    selectedSessionId = sessionId,
                    exportPreviewJson = null,
                    exportSummaryMetadata = null,
                    exportStatusMessage = null,
                    exportErrorMessage = null,
                )
            }
        }
    }

    fun toggleIncludeTranscript(include: Boolean) {
        _privacyExportState.update {
            it.copy(
                includeTranscript = include,
                exportPreviewJson = null, // invalida prévia anterior quando a flag muda
                exportSummaryMetadata = null,
                exportStatusMessage = null,
                exportErrorMessage = null,
            )
        }
    }

    fun dismissExportFeedback() {
        _privacyExportState.update {
            it.copy(
                exportStatusMessage = null,
                exportErrorMessage = null,
            )
        }
    }

    fun dismissDeleteFeedback() {
        _privacyExportState.update {
            it.copy(
                deleteStatusMessage = null,
                deleteErrorMessage = null,
            )
        }
    }

    fun clearTransientMessages() {
        _privacyExportState.update {
            it.copy(
                exportStatusMessage = null,
                exportErrorMessage = null,
                deleteStatusMessage = null,
                deleteErrorMessage = null,
            )
        }
    }

    suspend fun generateExportPreview(
        includeTranscript: Boolean = _privacyExportState.value.includeTranscript,
        sessionId: String? = _privacyExportState.value.selectedSessionId,
    ): String? =
        withContext(ioDispatcher) {
            _privacyExportState.update {
                it.copy(
                    isGeneratingPreview = true,
                    exportErrorMessage = null,
                    exportStatusMessage = null,
                )
            }
            try {
                val allSessions =
                    sessionRepository
                        .observeAll()
                        .first()
                        .sortedByDescending { it.createdAtUtcMs }
                val target =
                    sessionId?.let { id -> allSessions.firstOrNull { it.id == id } }
                        ?: allSessions.firstOrNull()
                        ?: run {
                            _privacyExportState.update {
                                it.copy(
                                    isGeneratingPreview = false,
                                    exportPreviewJson = null,
                                    exportSummaryMetadata = null,
                                    exportErrorMessage = "Nenhuma sessão disponível para exportar.",
                                )
                            }
                            return@withContext null
                        }
                val detail =
                    sessionRepository.observe(target.id).first() ?: run {
                        _privacyExportState.update {
                            it.copy(
                                isGeneratingPreview = false,
                                exportPreviewJson = null,
                                exportSummaryMetadata = null,
                                exportErrorMessage = "Não foi possível carregar os dados da sessão.",
                            )
                        }
                        return@withContext null
                    }
                val json = sessionExporter.exportSummaryJson(detail, includeTranscript = includeTranscript)
                val metadata =
                    ExportSummaryMetadata(
                        sessionId = detail.session.id,
                        dateLabel = formatExportDatePtBr(detail.session.createdAtUtcMs),
                        durationLabel = formatDurationMsMmSs(detail.session.durationActiveMs),
                        modeLabel = formatSessionModePtBr(detail.session.mode),
                        metricsSummary =
                            if (detail.session.isAcousticOnly) {
                                "Pausas e tempo de fala (modo acústico)"
                            } else {
                                "Ritmo, pausas, muletas e tempo de fala"
                            },
                        modelDisplayName = formatModelDisplayName(detail.session.modelId),
                        includesTranscript = includeTranscript,
                    )
                _privacyExportState.update {
                    it.copy(
                        selectedSessionId = target.id,
                        includeTranscript = includeTranscript,
                        exportPreviewJson = json,
                        exportSummaryMetadata = metadata,
                        isGeneratingPreview = false,
                        exportErrorMessage = null,
                    )
                }
                json
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isGeneratingPreview = false,
                        exportErrorMessage = t.message ?: "Não foi possível gerar a prévia do resumo.",
                    )
                }
                null
            }
        }

    suspend fun authorizeExport(includeTranscript: Boolean = _privacyExportState.value.includeTranscript): String? {
        val current = _privacyExportState.value
        val json =
            if (current.includeTranscript == includeTranscript && !current.exportPreviewJson.isNullOrBlank()) {
                current.exportPreviewJson
            } else {
                generateExportPreview(includeTranscript = includeTranscript, sessionId = current.selectedSessionId)
            }
        if (!json.isNullOrBlank()) {
            _privacyExportState.update {
                it.copy(exportStatusMessage = "Resumo pronto para compartilhamento.")
            }
        }
        return json
    }

    fun deleteSession(sessionId: String) {
        scope.launch(ioDispatcher) {
            runCatching { sessionRepository.delete(sessionId) }
            refreshAvailableSessions()
        }
    }

    fun deleteAllSessions() {
        scope.launch(ioDispatcher) {
            _privacyExportState.update {
                it.copy(
                    isDeletingAll = true,
                    deleteErrorMessage = null,
                    deleteStatusMessage = null,
                )
            }
            try {
                sessionRepository.deleteAll()
                goalRepository.deleteAll()
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        availableSessions = emptyList(),
                        selectedSessionId = null,
                        exportPreviewJson = null,
                        exportSummaryMetadata = null,
                        deleteStatusMessage = "Sessões e metas locais foram removidas.",
                    )
                }
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        deleteErrorMessage = t.message ?: "Não foi possível concluir a exclusão agora.",
                    )
                }
            }
        }
    }

    private companion object {
        val EXPORT_DATE_FORMATTER: DateTimeFormatter =
            DateTimeFormatter
                .ofPattern("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
                .withZone(ZoneId.systemDefault())

        fun formatExportDatePtBr(epochMs: Long): String = EXPORT_DATE_FORMATTER.format(Instant.ofEpochMilli(epochMs))

        fun formatSessionModePtBr(mode: SessionMode): String =
            when (mode) {
                SessionMode.FREE_SPEECH -> "Fala livre"
            }
    }
}
