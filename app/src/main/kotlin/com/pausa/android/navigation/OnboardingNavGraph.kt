package com.pausa.android.navigation

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.pausa.android.AppContainer
import com.pausa.android.PausaRoutes
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.onboarding.LastSessionSummary
import com.pausa.android.feature.onboarding.MicPermissionState
import com.pausa.android.feature.onboarding.OnboardingScreen
import com.pausa.android.feature.onboarding.PreparationScreen
import com.pausa.android.feature.onboarding.PreparationUiState
import com.pausa.android.feature.onboarding.TodayScreen
import com.pausa.android.feature.onboarding.TodayUiState
import com.pausa.android.feature.session.GoalPickerDialog

internal fun NavGraphBuilder.onboardingOnlyNavGraph(
    navController: NavController,
    container: AppContainer,
    prefs: UserPreferences,
    manifests: List<ModelManifest>,
    micPermissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onLaunchModelImport: (ModelManifest) -> Unit,
) {
    val orchestrator = container.sessionOrchestrator

    // S01 — Onboarding local
    composable(PausaRoutes.ONBOARDING) {
        OnboardingScreen(
            reduceMotion = prefs.reduceMotion,
            onContinue = {
                navController.navigate(PausaRoutes.PREPARATION)
            },
        )
    }

    // S02 — Preparação / Modelo / Permissão
    composable(PausaRoutes.PREPARATION) {
        val modelManagementState by orchestrator.modelManagementState.collectAsState()
        var useAcousticOnlyInPrep by rememberSaveable { mutableStateOf(false) }
        var isCompletingOnboarding by rememberSaveable { mutableStateOf(false) }
        val prepModel =
            manifests.firstOrNull { it.installState == ModelInstallState.INSTALLED }
                ?: manifests.firstOrNull()
        PreparationScreen(
            state =
                PreparationUiState(
                    model = prepModel,
                    allowModelDownload = false,
                    importingModelId = modelManagementState.importingModelId,
                    importPhase = modelManagementState.importPhase,
                    importProgress = modelManagementState.stageProgress,
                    statusMessage = modelManagementState.statusMessage,
                    errorMessage = modelManagementState.errorMessage,
                    micPermission = micPermissionState,
                    useAcousticOnly = useAcousticOnlyInPrep,
                    reduceMotion = prefs.reduceMotion,
                ),
            onDownloadModel = {
                prepModel?.let(onLaunchModelImport)
            },
            onImportLocalModel = {
                prepModel?.let(onLaunchModelImport)
            },
            onRetryModel = {
                prepModel?.let(onLaunchModelImport)
            },
            onCancelImport = {
                orchestrator.cancelModelImport()
            },
            onUseAcousticOnly = {
                useAcousticOnlyInPrep = true
                orchestrator.dismissModelFeedback()
            },
            onRequestMicPermission = onRequestMicPermission,
            onOpenSettings = onOpenAppSettings,
            onContinue = {
                if (!isCompletingOnboarding) {
                    isCompletingOnboarding = true
                    orchestrator.completeOnboarding()
                }
            },
        )
    }
}

internal fun NavGraphBuilder.todayNavGraph(
    navController: NavController,
    container: AppContainer,
    prefs: UserPreferences,
    isAcousticOnlyMode: Boolean,
) {
    val orchestrator = container.sessionOrchestrator

    // S03 — Hoje (tab raiz)
    composable(PausaRoutes.TODAY) {
        val summariesFlow = remember(container) { container.sessionRepository.observeSummaries() }
        val summaries by summariesFlow.collectAsState(initial = emptyList())
        val activeGoal by remember(container) {
            container.goalRepository.observeActive(SessionMode.FREE_SPEECH)
        }.collectAsState(initial = null)
        var showGoalPicker by rememberSaveable { mutableStateOf(false) }
        val lastSession =
            remember(summaries) {
                summaries
                    .maxByOrNull { it.session.createdAtUtcMs }
                    ?.let(LastSessionSummary::fromSessionSummary)
            }
        if (showGoalPicker) {
            GoalPickerDialog(
                selected = GoalPreset.of(activeGoal),
                targetWpmMin = prefs.targetWpmMin,
                targetWpmMax = prefs.targetWpmMax,
                isAcousticOnly = isAcousticOnlyMode,
                onSelect = { preset ->
                    orchestrator.selectGoal(preset)
                    showGoalPicker = false
                },
                onDismiss = { showGoalPicker = false },
            )
        }
        TodayScreen(
            state =
                TodayUiState(
                    defaultDurationSec = prefs.defaultDurationSec,
                    currentGoal = activeGoal,
                    lastSession = lastSession,
                    isAcousticOnlyMode = isAcousticOnlyMode,
                    reduceMotion = prefs.reduceMotion,
                ),
            onStartSession = {
                navController.navigate(PausaRoutes.SESSION_CONFIG)
            },
            onOpenLastSession = { sessionId ->
                navController.navigate(PausaRoutes.report(sessionId))
            },
            onOpenGoalSettings = { showGoalPicker = true },
        )
    }
}
