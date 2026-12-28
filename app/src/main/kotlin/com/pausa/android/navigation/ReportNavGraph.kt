package com.pausa.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pausa.android.AnalysisPhase
import com.pausa.android.AppContainer
import com.pausa.android.PausaRoutes
import com.pausa.android.core.domain.model.SessionDetailUiState
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.feature.report.ProcessingScreen
import com.pausa.android.feature.report.ReportScreen
import com.pausa.android.feature.report.ReviewSaveState
import com.pausa.android.feature.report.ReviewScreen
import com.pausa.android.feature.report.SessionDetailKeyUnavailableScreen
import com.pausa.android.feature.report.SessionDetailLoadingScreen
import com.pausa.android.feature.report.SessionDetailNotFoundScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun NavGraphBuilder.reportNavGraph(
    navController: NavController,
    container: AppContainer,
) {
    val orchestrator = container.sessionOrchestrator

    // S07 — Processando / Análise local
    composable(PausaRoutes.PROCESSING) {
        val analysisState by orchestrator.analysisState.collectAsState()
        var showCancelDialog by rememberSaveable { mutableStateOf(false) }
        BackHandler {
            showCancelDialog = true
        }
        val failedPhase = analysisState.phase as? AnalysisPhase.Failed
        ProcessingScreen(
            progress = analysisState.progress,
            activeStage = analysisState.activeStage,
            statusMessage = analysisState.statusMessage,
            errorMessage = failedPhase?.errorMessage,
            failedStage = failedPhase?.failedStage,
            isAcousticFallbackFailure = failedPhase?.isAcousticFallbackFailure == true,
            onRetry = { orchestrator.retryAnalysis() },
            showCancelDialog = showCancelDialog,
            onShowCancelDialogChange = { showCancelDialog = it },
            onUseAcousticOnly = {
                orchestrator.switchToAcousticOnlyDuringAnalysis()
            },
            onKeepIncomplete = {
                orchestrator.keepIncompleteDuringAnalysis()
                navController.navigateToToday()
            },
            onDiscardSession = {
                orchestrator.discardCurrentSession()
                navController.navigateToToday()
            },
        )
    }

    // S08 — Resultado
    composable(
        route = PausaRoutes.REPORT,
        arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
    ) { entry ->
        val sessionId = entry.arguments?.getString("sessionId").orEmpty()
        val coroutineScope = rememberCoroutineScope()
        val exitReport: () -> Unit = {
            coroutineScope.launch {
                orchestrator.finishReview(sessionId)
                if (!navController.popBackStack()) {
                    navController.navigateToToday()
                }
            }
        }
        val returnToToday = {
            coroutineScope.launch {
                orchestrator.finishReview(sessionId)
                if (!navController.popBackStack()) {
                    navController.navigateToToday()
                }
            }
            Unit
        }
        BackHandler(onBack = exitReport)
        val detailStateFlow =
            remember(container, sessionId) {
                container.sessionRepository.observeDetailState(sessionId)
            }
        val detailState by detailStateFlow.collectAsState(initial = SessionDetailUiState.Loading)
        when (val state = detailState) {
            SessionDetailUiState.Loading -> {
                SessionDetailLoadingScreen()
            }

            is SessionDetailUiState.NotFound -> {
                SessionDetailNotFoundScreen(onReturnToToday = returnToToday)
            }

            is SessionDetailUiState.KeyUnavailable -> {
                SessionDetailKeyUnavailableScreen(
                    reason = state.reason,
                    onReturnToToday = returnToToday,
                    onDeleteSession = {
                        orchestrator.deleteSession(sessionId)
                        returnToToday()
                    },
                )
            }

            is SessionDetailUiState.Ready -> {
                val currentDetail = state.detail
                val sessionGoal by produceState<TrainingGoal?>(null, currentDetail.session.goalId) {
                    value = currentDetail.session.goalId?.let { container.goalRepository.get(it) }
                }
                ReportScreen(
                    detail = currentDetail,
                    goal = sessionGoal,
                    onBack = exitReport,
                    onOpenReview = {
                        navController.navigate(PausaRoutes.review(sessionId))
                    },
                    onSelectFiller = { filler ->
                        navController.navigate(PausaRoutes.review(sessionId, filler.id))
                    },
                    onRepeatWithGoal = {
                        coroutineScope.launch {
                            orchestrator.prepareRepeat(currentDetail.session)
                            orchestrator.finishReview(sessionId)
                            navController.navigate(PausaRoutes.SESSION_CONFIG) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = false }
                            }
                        }
                    },
                )
            }
        }
    }

    // S09 — Ouvir trecho / Revisão
    composable(
        route = PausaRoutes.REVIEW,
        arguments =
            listOf(
                navArgument("sessionId") { type = NavType.StringType },
                navArgument("fillerId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
    ) { entry ->
        val sessionId = entry.arguments?.getString("sessionId").orEmpty()
        val fillerId = entry.arguments?.getString("fillerId")
        val coroutineScope = rememberCoroutineScope()
        val isPlaying by container.audioPlayer.isPlaying.collectAsState()
        val playbackError by container.audioPlayer.playbackError.collectAsState()
        DisposableEffect(sessionId) {
            onDispose {
                container.audioPlayer.clearError()
            }
        }
        val returnToToday = {
            orchestrator.stopPlayback()
            if (!navController.popBackStack()) {
                navController.navigateToToday()
            }
            Unit
        }
        val detailStateFlow =
            remember(container, sessionId) {
                container.sessionRepository.observeDetailState(sessionId)
            }
        val detailState by detailStateFlow.collectAsState(initial = SessionDetailUiState.Loading)
        DisposableEffect(Unit) {
            onDispose { orchestrator.stopPlayback() }
        }
        var reviewSaveState by remember(sessionId) { mutableStateOf<ReviewSaveState>(ReviewSaveState.Idle) }
        when (val state = detailState) {
            SessionDetailUiState.Loading -> {
                SessionDetailLoadingScreen()
            }

            is SessionDetailUiState.NotFound -> {
                SessionDetailNotFoundScreen(onReturnToToday = returnToToday)
            }

            is SessionDetailUiState.KeyUnavailable -> {
                SessionDetailKeyUnavailableScreen(
                    reason = state.reason,
                    onReturnToToday = returnToToday,
                    onDeleteSession = {
                        orchestrator.stopPlayback()
                        orchestrator.deleteSession(sessionId)
                        returnToToday()
                    },
                )
            }

            is SessionDetailUiState.Ready -> {
                val currentDetail = state.detail
                ReviewScreen(
                    detail = currentDetail,
                    isPlaying = isPlaying,
                    playbackPositionMsFlow = container.audioPlayer.currentPositionMs,
                    playbackErrorMessage = playbackError?.message,
                    initialSelectedFillerId = fillerId,
                    saveState = reviewSaveState,
                    onDismissSaveError = { reviewSaveState = ReviewSaveState.Idle },
                    onTogglePlayRange = { window ->
                        orchestrator.togglePlayRange(currentDetail, window)
                    },
                    onStopPlayback = {
                        orchestrator.stopPlayback()
                    },
                    onRetryPlayback = { window ->
                        orchestrator.togglePlayRange(currentDetail, window)
                    },
                    onSaveRevision = { editedText, updatedFillers ->
                        // Um segundo toque salvaria de novo com a lista de muletas já desatualizada
                        if (reviewSaveState !is ReviewSaveState.Saving) {
                            reviewSaveState = ReviewSaveState.Saving
                            coroutineScope.launch {
                                try {
                                    orchestrator.saveRevision(sessionId, editedText, updatedFillers)
                                    orchestrator.stopPlayback()
                                    reviewSaveState = ReviewSaveState.Idle
                                    navController.popBackStack()
                                } catch (ce: CancellationException) {
                                    reviewSaveState = ReviewSaveState.Idle
                                    throw ce
                                } catch (_: Throwable) {
                                    reviewSaveState =
                                        ReviewSaveState.Error(
                                            "Não foi possível salvar a revisão agora. Suas alterações foram mantidas para tentar novamente.",
                                        )
                                }
                            }
                        }
                    },
                    onBack = {
                        orchestrator.stopPlayback()
                        navController.popBackStack()
                    },
                )
            }
        }
    }
}
