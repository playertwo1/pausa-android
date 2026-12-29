package com.pausa.android.navigation

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.pausa.android.AppContainer
import com.pausa.android.BuildConfig
import com.pausa.android.PausaRoutes
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.settings.PrivacyScreen
import com.pausa.android.feature.settings.PrivacyUiState
import com.pausa.android.feature.settings.SettingsScreen
import com.pausa.android.feature.settings.SettingsUiState
import kotlinx.coroutines.launch

internal fun NavGraphBuilder.settingsNavGraph(
    navController: NavController,
    container: AppContainer,
    prefs: UserPreferences,
    manifests: List<ModelManifest>,
    onLaunchModelImport: (ModelManifest) -> Unit,
    onShareJson: (String) -> Unit,
) {
    val orchestrator = container.sessionOrchestrator

    // S12 — Ajustes (tab raiz)
    composable(PausaRoutes.SETTINGS) {
        val modelManagementState by orchestrator.modelManagementState.collectAsState()
        SettingsScreen(
            state =
                SettingsUiState(
                    preferences = prefs,
                    availableModels = manifests,
                    appVersion = BuildConfig.VERSION_NAME,
                    flavor = BuildConfig.FLAVOR,
                    allowModelDownload = false,
                    importingModelId = modelManagementState.importingModelId,
                    importPhase = modelManagementState.importPhase,
                    importProgress = modelManagementState.stageProgress,
                    modelStatusMessage = modelManagementState.statusMessage,
                    modelErrorMessage = modelManagementState.errorMessage,
                ),
            onDownloadOrImportModel = { model ->
                onLaunchModelImport(model)
            },
            onSelectActiveModel = { modelId ->
                orchestrator.setActiveModel(modelId)
            },
            onRemoveModel = { model ->
                orchestrator.removeModel(model.id)
            },
            onDismissModelFeedback = {
                orchestrator.dismissModelFeedback()
            },
            onCancelImport = {
                orchestrator.cancelModelImport()
            },
            onOpenMetronome = {
                navController.navigate(PausaRoutes.METRONOME)
            },
            onToggleReduceMotion = { enabled ->
                orchestrator.toggleReduceMotion(enabled)
            },
            onOpenPrivacy = {
                navController.navigate(PausaRoutes.PRIVACY)
            },
        )
    }

    // S13 — Privacidade e dados
    composable(PausaRoutes.PRIVACY) {
        val coroutineScope = rememberCoroutineScope()
        val privacyExportState by orchestrator.privacyExportState.collectAsState()
        LaunchedEffect(Unit) {
            orchestrator.refreshExportSessions()
        }
        DisposableEffect(Unit) {
            onDispose { orchestrator.clearPrivacyTransientMessages() }
        }
        PrivacyScreen(
            state =
                PrivacyUiState(
                    preferences = prefs,
                    availableSessions = privacyExportState.availableSessions,
                    selectedSessionId = privacyExportState.selectedSessionId,
                    includeTranscript = privacyExportState.includeTranscript,
                    exportSummaryMetadata = privacyExportState.exportSummaryMetadata,
                    exportPreviewJson = privacyExportState.exportPreviewJson,
                    isGeneratingPreview = privacyExportState.isGeneratingPreview,
                    isDeletingAll = privacyExportState.isDeletingAll,
                    exportStatusMessage = privacyExportState.exportStatusMessage,
                    exportErrorMessage = privacyExportState.exportErrorMessage,
                    deleteStatusMessage = privacyExportState.deleteStatusMessage,
                    deleteErrorMessage = privacyExportState.deleteErrorMessage,
                ),
            onNavigateBack = { navController.popBackStack() },
            onSelectRetentionPolicy = { policy ->
                orchestrator.updateRetentionPolicy(policy)
            },
            onToggleSaveTranscriptByDefault = { enabled ->
                orchestrator.toggleSaveTranscriptByDefault(enabled)
            },
            onSelectSession = { sessionId ->
                orchestrator.selectExportSession(sessionId)
            },
            onToggleIncludeTranscript = { include ->
                orchestrator.toggleIncludeTranscript(include)
            },
            onGenerateExportPreview = { include ->
                coroutineScope.launch {
                    orchestrator.generateExportPreview(include)
                }
            },
            onAuthorizeExport = { include ->
                coroutineScope.launch {
                    val json = orchestrator.authorizeExport(include)
                    if (!json.isNullOrBlank()) {
                        onShareJson(json)
                    }
                }
            },
            onDismissExportFeedback = {
                orchestrator.dismissExportFeedback()
            },
            onDeleteAllSessions = {
                orchestrator.deleteAllSessions()
            },
            onDismissDeleteFeedback = {
                orchestrator.dismissDeleteFeedback()
            },
        )
    }
}
