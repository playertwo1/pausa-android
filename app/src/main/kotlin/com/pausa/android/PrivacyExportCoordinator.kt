package com.pausa.android

import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SessionRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PrivacyExportCoordinator(
    private val scope: CoroutineScope,
    private val sessionRepository: SessionRepository,
    private val goalRepository: GoalRepository,
    private val sessionExporter: SessionExporter,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val _privacyExportState = MutableStateFlow(PrivacyExportState())
    val privacyExportState: StateFlow<PrivacyExportState> = _privacyExportState.asStateFlow()

    fun toggleIncludeTranscript(include: Boolean) {
        _privacyExportState.update {
            it.copy(
                includeTranscript = include,
                exportPreviewJson = null, // invalida prévia anterior quando a flag muda
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    suspend fun generateExportPreview(includeTranscript: Boolean = _privacyExportState.value.includeTranscript): String? =
        withContext(ioDispatcher) {
            _privacyExportState.update {
                it.copy(isGeneratingPreview = true, errorMessage = null, statusMessage = null)
            }
            try {
                val latest =
                    sessionRepository
                        .observeAll()
                        .first()
                        .maxByOrNull { it.createdAtUtcMs }
                        ?: run {
                            _privacyExportState.update {
                                it.copy(
                                    isGeneratingPreview = false,
                                    exportPreviewJson = null,
                                    errorMessage = "Nenhuma sessão disponível para exportar.",
                                )
                            }
                            return@withContext null
                        }
                val detail =
                    sessionRepository.observe(latest.id).first() ?: run {
                        _privacyExportState.update {
                            it.copy(
                                isGeneratingPreview = false,
                                exportPreviewJson = null,
                                errorMessage = "Não foi possível carregar os dados da sessão.",
                            )
                        }
                        return@withContext null
                    }
                val json = sessionExporter.exportSummaryJson(detail, includeTranscript = includeTranscript)
                _privacyExportState.update {
                    it.copy(
                        includeTranscript = includeTranscript,
                        exportPreviewJson = json,
                        isGeneratingPreview = false,
                        errorMessage = null,
                    )
                }
                json
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isGeneratingPreview = false,
                        errorMessage = t.message ?: "Não foi possível gerar a prévia JSON.",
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
                generateExportPreview(includeTranscript)
            }
        if (!json.isNullOrBlank()) {
            _privacyExportState.update {
                it.copy(statusMessage = "Resumo JSON pronto para compartilhamento.")
            }
        }
        return json
    }

    fun deleteSession(sessionId: String) {
        scope.launch(ioDispatcher) {
            runCatching { sessionRepository.delete(sessionId) }
        }
    }

    fun deleteAllSessions() {
        scope.launch(ioDispatcher) {
            _privacyExportState.update { it.copy(isDeletingAll = true, errorMessage = null, statusMessage = null) }
            try {
                sessionRepository.deleteAll()
                goalRepository.deleteAll()
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        exportPreviewJson = null,
                        statusMessage = "Sessões e metas locais foram removidas.",
                    )
                }
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        errorMessage = t.message ?: "Não foi possível concluir a exclusão agora.",
                    )
                }
            }
        }
    }
}
