package com.pausa.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.onboarding.MicPermissionState
import com.pausa.android.navigation.historyNavGraph
import com.pausa.android.navigation.onboardingNavGraph
import com.pausa.android.navigation.reportNavGraph
import com.pausa.android.navigation.sessionNavGraph
import com.pausa.android.navigation.settingsNavGraph
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

object PausaRoutes {
    const val ONBOARDING = "onboarding"
    const val PREPARATION = "preparation"
    const val TODAY = "today"
    const val SESSION_CONFIG = "session_config"
    const val SESSION_RUN = "session_run"
    const val METRONOME = "metronome"
    const val PROCESSING = "processing"
    const val REPORT = "report/{sessionId}"
    const val REVIEW = "review/{sessionId}?fillerId={fillerId}"
    const val HISTORY = "history"
    const val EVOLUTION = "evolution"
    const val SETTINGS = "settings"
    const val PRIVACY = "privacy"
    const val INTERRUPTED = "interrupted"

    fun report(sessionId: String) = "report/$sessionId"
    fun review(sessionId: String, fillerId: String? = null): String =
        if (fillerId.isNullOrBlank()) "review/$sessionId" else "review/$sessionId?fillerId=$fillerId"
}

private val ROOT_TABS = setOf(
    PausaRoutes.TODAY,
    PausaRoutes.HISTORY,
    PausaRoutes.SETTINGS,
)

@Composable
fun PausaNavHost(
    container: AppContainer,
    micPermissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onShareJson: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefsOrNull by container.preferencesRepository.observe().collectAsState(initial = null)
    val loadedPrefs = prefsOrNull
    if (loadedPrefs == null) {
        // Aguarda DataStore carregar antes de montar o NavHost para manter startDestination estável em rotações.
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(PausaColors.Background),
        )
        return
    }

    PausaNavHostLoaded(
        container = container,
        prefs = loadedPrefs,
        micPermissionState = micPermissionState,
        onRequestMicPermission = onRequestMicPermission,
        onOpenAppSettings = onOpenAppSettings,
        onShareJson = onShareJson,
        modifier = modifier,
    )
}

@Composable
private fun PausaNavHostLoaded(
    container: AppContainer,
    prefs: UserPreferences,
    micPermissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onShareJson: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val orchestrator = container.sessionOrchestrator

    val manifests by container.modelRepository.observeManifests().collectAsState(initial = emptyList())
    val controllerState by remember(container.sessionController) {
        container.sessionController.snapshot.map { it.state }.distinctUntilChanged()
    }.collectAsState(initial = container.sessionController.snapshot.value.state)
    val lastReportSessionId by remember(orchestrator) {
        orchestrator.analysisState.map { it.lastReportSessionId }.distinctUntilChanged()
    }.collectAsState(initial = orchestrator.analysisState.value.lastReportSessionId)

    val startDestination = remember {
        if (prefs.onboardingCompleted) PausaRoutes.TODAY else PausaRoutes.ONBOARDING
    }

    // Sincroniza a tela visível com o estado ativo do controlador (incl. recriação por rotação).
    LaunchedEffect(controllerState, lastReportSessionId) {
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        when (controllerState) {
            SessionState.PREPARING,
            SessionState.COUNTDOWN,
            SessionState.RECORDING,
            SessionState.USER_PAUSED,
            -> {
                if (currentRoute != PausaRoutes.SESSION_RUN) {
                    navController.navigate(PausaRoutes.SESSION_RUN) {
                        launchSingleTop = true
                    }
                }
            }

            SessionState.RECOVER_OR_DISCARD -> {
                if (currentRoute != PausaRoutes.INTERRUPTED) {
                    navController.navigate(PausaRoutes.INTERRUPTED) {
                        popUpTo(PausaRoutes.TODAY) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }

            SessionState.FINALIZING, SessionState.ANALYZING -> {
                if (currentRoute != PausaRoutes.PROCESSING) {
                    navController.navigate(PausaRoutes.PROCESSING) {
                        launchSingleTop = true
                    }
                }
            }

            SessionState.REVIEW -> {
                val reportId = lastReportSessionId
                if (reportId != null &&
                    currentRoute != PausaRoutes.REPORT &&
                    currentRoute != PausaRoutes.REVIEW
                ) {
                    navController.navigate(PausaRoutes.report(reportId)) {
                        popUpTo(PausaRoutes.TODAY) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }

            else -> Unit
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in ROOT_TABS

    val selectedTab = when (currentRoute) {
        PausaRoutes.HISTORY -> PausaTab.HISTORY
        PausaRoutes.SETTINGS -> PausaTab.SETTINGS
        else -> PausaTab.TODAY
    }

    val activeInstalledModel = prefs.activeModelId?.let { activeId ->
        manifests.firstOrNull { it.id == activeId && it.installState == ModelInstallState.INSTALLED }
    }
    val isAcousticOnlyMode = activeInstalledModel == null

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = PausaColors.Background,
        bottomBar = {
            if (showBottomBar) {
                PausaBottomBar(
                    selected = selectedTab,
                    onSelect = { tab ->
                        val targetRoute = when (tab) {
                            PausaTab.TODAY -> PausaRoutes.TODAY
                            PausaTab.HISTORY -> PausaRoutes.HISTORY
                            PausaTab.SETTINGS -> PausaRoutes.SETTINGS
                        }
                        navController.navigate(targetRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
            ) {
                onboardingNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    manifests = manifests,
                    isAcousticOnlyMode = isAcousticOnlyMode,
                    micPermissionState = micPermissionState,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenAppSettings = onOpenAppSettings,
                )
                sessionNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    isAcousticOnlyMode = isAcousticOnlyMode,
                    micPermissionState = micPermissionState,
                    onRequestMicPermission = onRequestMicPermission,
                )
                reportNavGraph(
                    navController = navController,
                    container = container,
                )
                historyNavGraph(
                    navController = navController,
                    container = container,
                )
                settingsNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    manifests = manifests,
                    onShareJson = onShareJson,
                )
            }
        }
    }
}
