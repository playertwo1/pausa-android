package com.pausa.android

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pausa.android.core.audio.SessionControllerSnapshot
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.onboarding.MicPermissionState
import com.pausa.android.navigation.historyNavGraph
import com.pausa.android.navigation.onboardingOnlyNavGraph
import com.pausa.android.navigation.reportNavGraph
import com.pausa.android.navigation.sessionNavGraph
import com.pausa.android.navigation.settingsNavGraph
import com.pausa.android.navigation.todayNavGraph
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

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

    fun review(
        sessionId: String,
        fillerId: String? = null,
    ): String = if (fillerId.isNullOrBlank()) "review/$sessionId" else "review/$sessionId?fillerId=$fillerId"
}

private val ROOT_TABS =
    setOf(
        PausaRoutes.TODAY,
        PausaRoutes.HISTORY,
        PausaRoutes.SETTINGS,
    )

/**
 * Rastreia se `SESSION_RUN` já entrou em `PREPARING` ou `COUNTDOWN` para que uma
 * transição subsequente para `IDLE` (ex.: interrupção em background durante a contagem)
 * retorne para `SESSION_CONFIG` em vez de prender o usuário em `TransitionalContent`.
 */
internal class SessionRunIdleRecoveryTracker {
    private var enteredPreRecordingOnSessionRun: Boolean = false

    fun onStateChanged(
        state: SessionState,
        isOnSessionRun: Boolean,
    ): Boolean {
        if (!isOnSessionRun) {
            enteredPreRecordingOnSessionRun = false
            return false
        }
        return when (state) {
            SessionState.PREPARING, SessionState.COUNTDOWN -> {
                enteredPreRecordingOnSessionRun = true
                false
            }
            SessionState.IDLE -> {
                if (enteredPreRecordingOnSessionRun) {
                    enteredPreRecordingOnSessionRun = false
                    true
                } else {
                    false
                }
            }
            else -> {
                enteredPreRecordingOnSessionRun = false
                false
            }
        }
    }
}

@Composable
fun PausaNavHost(
    container: AppContainer,
    micPermissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onShareJson: (String) -> Unit,
    modifier: Modifier = Modifier,
    micPermissionGrantTick: Int = 0,
) {
    val preferencesFlow = remember(container) { container.preferencesRepository.observe() }
    val prefsOrNull by preferencesFlow.collectAsState(initial = null)
    val loadedPrefs = prefsOrNull
    if (loadedPrefs == null) {
        // Aguarda DataStore carregar antes de montar o NavHost para manter startDestination estável em rotações.
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(PausaColors.Background),
        )
        return
    }

    PausaNavHostLoaded(
        container = container,
        prefs = loadedPrefs,
        micPermissionState = micPermissionState,
        micPermissionGrantTick = micPermissionGrantTick,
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
    micPermissionGrantTick: Int,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onShareJson: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val orchestrator = container.sessionOrchestrator

    val manifestsFlow = remember(container) { container.modelRepository.observeManifests() }
    val manifests by manifestsFlow.collectAsState(initial = emptyList())

    var pendingImportModelId by rememberSaveable { mutableStateOf<String?>(null) }
    val importModelLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            val modelId = pendingImportModelId
            pendingImportModelId = null
            val manifest = modelId?.let { id -> manifests.firstOrNull { it.id == id } }
            if (uri != null && manifest != null) {
                launchStreamModelImport(
                    context = context,
                    uri = uri,
                    manifest = manifest,
                    orchestrator = orchestrator,
                )
            }
        }
    val launchModelImport: (ModelManifest) -> Unit = { manifest ->
        pendingImportModelId = manifest.id
        importModelLauncher.launch(arrayOf("*/*"))
    }

    if (!prefs.onboardingCompleted) {
        OnboardingOnlyNavHost(
            container = container,
            prefs = prefs,
            manifests = manifests,
            micPermissionState = micPermissionState,
            onRequestMicPermission = onRequestMicPermission,
            onOpenAppSettings = onOpenAppSettings,
            onLaunchModelImport = launchModelImport,
            modifier = modifier,
        )
    } else {
        MainAppNavHost(
            container = container,
            prefs = prefs,
            manifests = manifests,
            micPermissionState = micPermissionState,
            micPermissionGrantTick = micPermissionGrantTick,
            onRequestMicPermission = onRequestMicPermission,
            onOpenAppSettings = onOpenAppSettings,
            onLaunchModelImport = launchModelImport,
            onShareJson = onShareJson,
            modifier = modifier,
        )
    }
}

@Composable
private fun OnboardingOnlyNavHost(
    container: AppContainer,
    prefs: UserPreferences,
    manifests: List<ModelManifest>,
    micPermissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onLaunchModelImport: (ModelManifest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background),
    ) {
        NavHost(
            navController = navController,
            startDestination = PausaRoutes.ONBOARDING,
        ) {
            onboardingOnlyNavGraph(
                navController = navController,
                container = container,
                prefs = prefs,
                manifests = manifests,
                micPermissionState = micPermissionState,
                onRequestMicPermission = onRequestMicPermission,
                onOpenAppSettings = onOpenAppSettings,
                onLaunchModelImport = onLaunchModelImport,
            )
        }
    }
}

@Composable
private fun MainAppNavHost(
    container: AppContainer,
    prefs: UserPreferences,
    manifests: List<ModelManifest>,
    micPermissionState: MicPermissionState,
    micPermissionGrantTick: Int,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onLaunchModelImport: (ModelManifest) -> Unit,
    onShareJson: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val orchestrator = container.sessionOrchestrator

    val analysisPhase by remember(orchestrator) {
        orchestrator.analysisState.map { it.phase }.distinctUntilChanged()
    }.collectAsState(initial = AnalysisPhase.Idle)
    val lastReportSessionId by remember(orchestrator) {
        orchestrator.analysisState.map { it.lastReportSessionId }.distinctUntilChanged()
    }.collectAsState(initial = null)

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val idleRecoveryTracker = remember { SessionRunIdleRecoveryTracker() }

    // Sincroniza a tela visível com o estado ativo do controlador (incl. recriação por rotação).
    SessionRouteSynchronizer(
        snapshotFlow = container.sessionController.snapshot,
        lastReportSessionId = lastReportSessionId,
        currentRoute = currentRoute,
        analysisPhase = analysisPhase,
        onSyncRoute = { sessionState, reportId ->
            val activeRoute = navController.currentBackStackEntry?.destination?.route
            val shouldRecoverToConfig =
                idleRecoveryTracker.onStateChanged(
                    state = sessionState,
                    isOnSessionRun = activeRoute == PausaRoutes.SESSION_RUN,
                )
            val isAnalysisFailed = analysisPhase is AnalysisPhase.Failed
            when {
                isAnalysisFailed || sessionState == SessionState.FAILED -> {
                    if (activeRoute != PausaRoutes.PROCESSING) {
                        navController.navigate(PausaRoutes.PROCESSING) {
                            launchSingleTop = true
                        }
                    }
                }

                sessionState == SessionState.PREPARING ||
                    sessionState == SessionState.COUNTDOWN ||
                    sessionState == SessionState.RECORDING ||
                    sessionState == SessionState.USER_PAUSED
                -> {
                    if (activeRoute != PausaRoutes.SESSION_RUN) {
                        navController.navigate(PausaRoutes.SESSION_RUN) {
                            launchSingleTop = true
                        }
                        if (sessionState == SessionState.PREPARING ||
                            sessionState == SessionState.COUNTDOWN
                        ) {
                            idleRecoveryTracker.onStateChanged(
                                state = sessionState,
                                isOnSessionRun = true,
                            )
                        }
                    }
                }

                sessionState == SessionState.RECOVER_OR_DISCARD -> {
                    if (activeRoute != PausaRoutes.INTERRUPTED) {
                        navController.navigate(PausaRoutes.INTERRUPTED) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                }

                sessionState == SessionState.FINALIZING ||
                    sessionState == SessionState.ANALYZING
                -> {
                    if (activeRoute != PausaRoutes.PROCESSING) {
                        navController.navigate(PausaRoutes.PROCESSING) {
                            launchSingleTop = true
                        }
                    }
                }

                sessionState == SessionState.REVIEW -> {
                    if (reportId != null &&
                        activeRoute != PausaRoutes.REPORT &&
                        activeRoute != PausaRoutes.REVIEW
                    ) {
                        navController.navigate(PausaRoutes.report(reportId)) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                }

                sessionState == SessionState.IDLE -> {
                    if (shouldRecoverToConfig) {
                        if (!navController.popBackStack(PausaRoutes.SESSION_CONFIG, inclusive = false)) {
                            navController.navigate(PausaRoutes.SESSION_CONFIG) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    } else if (activeRoute == PausaRoutes.PROCESSING &&
                        analysisPhase is AnalysisPhase.Idle
                    ) {
                        navController.navigate(PausaRoutes.TODAY) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = true }
                        }
                    }
                }

                else -> Unit
            }
        },
    )

    val showBottomBar = currentRoute in ROOT_TABS

    val selectedTab =
        when (currentRoute) {
            PausaRoutes.HISTORY -> PausaTab.HISTORY
            PausaRoutes.SETTINGS -> PausaTab.SETTINGS
            else -> PausaTab.TODAY
        }

    val activeInstalledModel =
        prefs.activeModelId?.let { activeId ->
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
                        val targetRoute =
                            when (tab) {
                                PausaTab.TODAY -> PausaRoutes.TODAY
                                PausaTab.HISTORY -> PausaRoutes.HISTORY
                                PausaTab.SETTINGS -> PausaRoutes.SETTINGS
                            }
                        if (targetRoute == currentRoute) return@PausaBottomBar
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
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = PausaRoutes.TODAY,
            ) {
                todayNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    isAcousticOnlyMode = isAcousticOnlyMode,
                )
                sessionNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    isAcousticOnlyMode = isAcousticOnlyMode,
                    micPermissionState = micPermissionState,
                    micPermissionGrantTick = micPermissionGrantTick,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenAppSettings = onOpenAppSettings,
                )
                reportNavGraph(
                    navController = navController,
                    container = container,
                )
                historyNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                )
                settingsNavGraph(
                    navController = navController,
                    container = container,
                    prefs = prefs,
                    manifests = manifests,
                    onLaunchModelImport = onLaunchModelImport,
                    onShareJson = onShareJson,
                )
            }
        }
    }
}

@Composable
internal fun SessionRouteSynchronizer(
    snapshotFlow: StateFlow<SessionControllerSnapshot>,
    lastReportSessionId: String?,
    currentRoute: String? = null,
    analysisPhase: AnalysisPhase = AnalysisPhase.Idle,
    onSyncRoute: (sessionState: SessionState, lastReportSessionId: String?) -> Unit,
) {
    val sessionStateFlow =
        remember(snapshotFlow) {
            snapshotFlow
                .map { it.state }
                .distinctUntilChanged()
        }
    val initialState = remember(snapshotFlow) { snapshotFlow.value.state }
    val sessionState by sessionStateFlow.collectAsState(initial = initialState)

    LaunchedEffect(sessionState, analysisPhase, lastReportSessionId, currentRoute) {
        onSyncRoute(sessionState, lastReportSessionId)
    }
}

private fun launchStreamModelImport(
    context: Context,
    uri: Uri,
    manifest: ModelManifest,
    orchestrator: SessionOrchestrator,
) {
    val resolver = context.contentResolver
    val queriedSizeBytes = queryUriSizeBytes(context, uri)
    orchestrator.startLocalModelImport(
        manifest = manifest,
        openInputStream = {
            resolver.openInputStream(uri)
                ?: throw IOException("Não foi possível abrir o arquivo selecionado.")
        },
        expectedSizeBytes = queriedSizeBytes,
    )
}

private fun queryUriSizeBytes(
    context: Context,
    uri: Uri,
): Long? {
    val queried =
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
                        cursor.getLong(sizeIndex).takeIf { it >= 0L }
                    } else {
                        null
                    }
                }
        }.getOrNull()
    if (queried != null) return queried

    return runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            afd.length.takeIf { it >= 0L }
        }
    }.getOrNull()
}
