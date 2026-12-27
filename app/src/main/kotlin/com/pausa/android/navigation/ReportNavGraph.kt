package com.pausa.android.navigation

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pausa.android.AppContainer
import com.pausa.android.PausaRoutes
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.feature.report.ProcessingScreen
import com.pausa.android.feature.report.ReportScreen
import com.pausa.android.feature.report.ReviewScreen
import kotlinx.coroutines.launch

internal fun NavGraphBuilder.reportNavGraph(
    navController: NavController,
    container: AppContainer,
) {
    val orchestrator = container.sessionOrchestrator

    // S07 — Processando / Análise local
    composable(PausaRoutes.PROCESSING) {
        val analysisState by orchestrator.analysisState.collectAsState()
        ResetToTodayBackHandler(
            onBeforeReset = { orchestrator.discardCurrentSession() },
            navController = navController,
        )
        ProcessingScreen(
            progress = analysisState.progress,
            activeStage = analysisState.activeStage,
            statusMessage = analysisState.statusMessage,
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
        SuspendResetToTodayBackHandler(
            onBeforeReset = { orchestrator.finishReview(sessionId) },
            navController = navController,
        )
        val detail by container.sessionRepository.observe(sessionId).collectAsState(initial = null)
        detail?.let { currentDetail ->
            val sessionGoal by produceState<TrainingGoal?>(null, currentDetail.session.goalId) {
                value = currentDetail.session.goalId?.let { container.goalRepository.get(it) }
            }
            ReportScreen(
                detail = currentDetail,
                goal = sessionGoal,
                onBack = {
                    coroutineScope.launch {
                        orchestrator.finishReview(sessionId)
                        navController.navigateToToday()
                    }
                },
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
        val playbackPositionMs by container.audioPlayer.currentPositionMs.collectAsState()
        val detail by container.sessionRepository.observe(sessionId).collectAsState(initial = null)
        var isSavingRevision by remember { mutableStateOf(false) }
        detail?.let { currentDetail ->
            ReviewScreen(
                detail = currentDetail,
                isPlaying = isPlaying,
                playbackPositionMs = playbackPositionMs,
                initialSelectedFillerId = fillerId,
                onTogglePlayRange = { window ->
                    orchestrator.togglePlayRange(currentDetail, window)
                },
                onSaveRevision = { editedText, updatedFillers ->
                    // Um segundo toque salvaria de novo com a lista de muletas já desatualizada
                    if (!isSavingRevision) {
                        isSavingRevision = true
                        coroutineScope.launch {
                            orchestrator.saveRevision(sessionId, editedText, updatedFillers)
                            orchestrator.stopPlayback()
                            navController.popBackStack()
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
