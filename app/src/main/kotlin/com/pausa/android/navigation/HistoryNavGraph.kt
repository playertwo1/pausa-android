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
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.history.EvolutionScreen
import com.pausa.android.feature.history.HistoryItemUi
import com.pausa.android.feature.history.HistoryPeriodFilter
import com.pausa.android.feature.history.HistoryScreen
import com.pausa.android.feature.history.buildEvolutionSeries

internal fun NavGraphBuilder.historyNavGraph(
    navController: NavController,
    container: AppContainer,
    prefs: UserPreferences,
) {
    val orchestrator = container.sessionOrchestrator

    // S10 — Histórico (tab raiz)
    composable(PausaRoutes.HISTORY) {
        val summariesFlow = remember(container) { container.sessionRepository.observeSummaries() }
        val summariesOrNull by summariesFlow.collectAsState(initial = null)
        val isHistoryLoading = summariesOrNull == null
        val summaries = summariesOrNull.orEmpty()
        val historyItems = remember(summaries) { summaries.map(HistoryItemUi::fromSessionSummary) }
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
            isLoading = isHistoryLoading,
        )
    }

    // S11 — Evolução
    composable(PausaRoutes.EVOLUTION) {
        val summariesFlow = remember(container) { container.sessionRepository.observeSummaries() }
        val summariesOrNull by summariesFlow.collectAsState(initial = null)
        val isHistoryLoading = summariesOrNull == null
        val summaries = summariesOrNull.orEmpty()
        val seriesList =
            remember(summaries) {
                buildEvolutionSeries(summaries.map(HistoryItemUi::fromSessionSummary))
            }
        var selectedEvolutionSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
        EvolutionScreen(
            seriesList = seriesList,
            selectedSeriesKey = selectedEvolutionSeriesKey,
            onSelectSeries = { selectedEvolutionSeriesKey = it },
            onBack = { navController.popBackStack() },
            isLoading = isHistoryLoading,
            targetWpmMin = prefs.targetWpmMin,
            targetWpmMax = prefs.targetWpmMax,
        )
    }
}
