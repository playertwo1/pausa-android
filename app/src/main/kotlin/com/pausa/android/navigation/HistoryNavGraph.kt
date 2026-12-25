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
import com.pausa.android.core.domain.model.SessionSummaryMetrics
import com.pausa.android.feature.history.EvolutionScreen
import com.pausa.android.feature.history.HistoryItemUi
import com.pausa.android.feature.history.HistoryPeriodFilter
import com.pausa.android.feature.history.HistoryScreen
import com.pausa.android.feature.history.buildEvolutionSeries

internal fun NavGraphBuilder.historyNavGraph(
    navController: NavController,
    container: AppContainer,
) {
    val orchestrator = container.sessionOrchestrator

    // S10 — Histórico (tab raiz)
    composable(PausaRoutes.HISTORY) {
        val summaries by container.sessionRepository.observeSummaries().collectAsState(initial = emptyList())
        val historyItems = remember(summaries) { summaries.map(SessionSummaryMetrics::toHistoryItemUi) }
        var selectedHistoryPeriod by rememberSaveable { mutableStateOf(HistoryPeriodFilter.DAYS_30) }
        HistoryScreen(
            items = historyItems,
            selectedPeriod = selectedHistoryPeriod,
            onSelectPeriod = { selectedHistoryPeriod = it },
            onOpenReport = { sessionId ->
                navController.navigate(PausaRoutes.report(sessionId))
            },
            onDeleteSession = { sessionId ->
                orchestrator.deleteSession(sessionId)
            },
            onOpenEvolution = {
                navController.navigate(PausaRoutes.EVOLUTION)
            },
        )
    }

    // S11 — Evolução
    composable(PausaRoutes.EVOLUTION) {
        val summaries by container.sessionRepository.observeSummaries().collectAsState(initial = emptyList())
        val seriesList = remember(summaries) {
            buildEvolutionSeries(summaries.map(SessionSummaryMetrics::toHistoryItemUi))
        }
        var selectedEvolutionSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
        EvolutionScreen(
            seriesList = seriesList,
            selectedSeriesKey = selectedEvolutionSeriesKey,
            onSelectSeries = { selectedEvolutionSeriesKey = it },
            onBack = { navController.popBackStack() },
        )
    }
}

private fun SessionSummaryMetrics.toHistoryItemUi(): HistoryItemUi = HistoryItemUi(
    session = session,
    wpmGlobal = wpmGlobal,
    pauseMedianMs = pauseMedianMs,
    isAcousticOnly = session.isAcousticOnly || wpmGlobal == null,
)
