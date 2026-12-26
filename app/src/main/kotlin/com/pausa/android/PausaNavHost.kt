package com.pausa.android

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.history.EvolutionScreen
import com.pausa.android.feature.history.HistoryItemUi
import com.pausa.android.feature.history.HistoryPeriodFilter
import com.pausa.android.feature.history.HistoryScreen
import com.pausa.android.feature.history.buildEvolutionSeries
import com.pausa.android.feature.onboarding.LastSessionSummary
import com.pausa.android.feature.onboarding.MicPermissionState
import com.pausa.android.feature.onboarding.OnboardingScreen
import com.pausa.android.feature.onboarding.PreparationScreen
import com.pausa.android.feature.onboarding.PreparationUiState
import com.pausa.android.feature.onboarding.TodayScreen
import com.pausa.android.feature.onboarding.TodayUiState
import com.pausa.android.feature.report.ReportScreen
import com.pausa.android.feature.report.ProcessingScreen
import com.pausa.android.feature.report.ReviewScreen
import com.pausa.android.feature.session.GoalPickerDialog
import com.pausa.android.feature.session.MetronomeScreen
import com.pausa.android.feature.session.SessionConfigScreen
import com.pausa.android.feature.session.SessionConfigState
import com.pausa.android.feature.session.SessionInterruptedScreen
import com.pausa.android.feature.session.SessionRunScreen
import com.pausa.android.feature.session.SessionRunUiState
import com.pausa.android.feature.settings.PrivacyScreen
import com.pausa.android.feature.settings.PrivacyUiState
import com.pausa.android.feature.settings.SettingsScreen
import com.pausa.android.feature.settings.SettingsUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    val navController = rememberNavController()
    val coroutineScope = rememberCoroutineScope()
    val orchestrator = container.sessionOrchestrator

    val manifests by container.modelRepository.observeManifests().collectAsState(initial = emptyList())
    val sessionSummariesOrNull by container.sessionRepository.observeSummaries().collectAsState(initial = null)
    val isHistoryLoading = sessionSummariesOrNull == null
    val sessionSummaries = sessionSummariesOrNull.orEmpty()
    val controllerSnapshot by container.sessionController.snapshot.collectAsState()
    val analysisState by orchestrator.analysisState.collectAsState()
    val privacyExportState by orchestrator.privacyExportState.collectAsState()
    val modelManagementState by orchestrator.modelManagementState.collectAsState()
    val currentTopic by orchestrator.currentTopic.collectAsState()
    val activeGoal by remember(container) {
        container.goalRepository.observeActive(SessionMode.FREE_SPEECH)
    }.collectAsState(initial = null)
    var showGoalPicker by rememberSaveable { mutableStateOf(false) }
    val isPlaying by container.audioPlayer.isPlaying.collectAsState()
    val playbackPositionMs by container.audioPlayer.currentPositionMs.collectAsState()

    var pendingImportManifest by remember { mutableStateOf<ModelManifest?>(null) }
    val importModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val manifest = pendingImportManifest
        pendingImportManifest = null
        if (uri != null && manifest != null) {
            coroutineScope.launch {
                importModelFromUri(
                    context = context,
                    uri = uri,
                    manifest = manifest,
                    orchestrator = orchestrator,
                )
            }
        }
    }
    val launchModelImport: (ModelManifest) -> Unit = { manifest ->
        pendingImportManifest = manifest
        importModelLauncher.launch(arrayOf("*/*"))
    }

    val startDestination = remember {
        if (prefs.onboardingCompleted) PausaRoutes.TODAY else PausaRoutes.ONBOARDING
    }

    var useAcousticOnlyInPrep by rememberSaveable { mutableStateOf(false) }
    var selectedHistoryPeriod by rememberSaveable { mutableStateOf(HistoryPeriodFilter.DAYS_30) }
    var selectedEvolutionSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }

    // Mapeamento de resumos para S03 (última sessão), S10 (histórico) e S11 (evolução).
    val historyItems = remember(sessionSummaries) {
        sessionSummaries.map { HistoryItemUi.fromSessionSummary(it) }
    }
    val lastSession = remember(sessionSummaries) {
        sessionSummaries.maxByOrNull { it.session.createdAtUtcMs }
            ?.let { LastSessionSummary.fromSessionSummary(it) }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val idleRecoveryTracker = remember { SessionRunIdleRecoveryTracker() }

    // Sincroniza a tela visível com o estado ativo do controlador (incl. recriação por rotação).
    LaunchedEffect(controllerSnapshot.state, analysisState.lastReportSessionId, currentRoute) {
        val activeRoute = navController.currentBackStackEntry?.destination?.route
        val shouldRecoverToConfig = idleRecoveryTracker.onStateChanged(
            state = controllerSnapshot.state,
            isOnSessionRun = activeRoute == PausaRoutes.SESSION_RUN,
        )
        when (controllerSnapshot.state) {
            SessionState.PREPARING,
            SessionState.COUNTDOWN,
            SessionState.RECORDING,
            SessionState.USER_PAUSED,
            -> {
                if (activeRoute != PausaRoutes.SESSION_RUN) {
                    navController.navigate(PausaRoutes.SESSION_RUN) {
                        launchSingleTop = true
                    }
                    if (controllerSnapshot.state == SessionState.PREPARING ||
                        controllerSnapshot.state == SessionState.COUNTDOWN
                    ) {
                        idleRecoveryTracker.onStateChanged(
                            state = controllerSnapshot.state,
                            isOnSessionRun = true,
                        )
                    }
                }
            }

            SessionState.RECOVER_OR_DISCARD -> {
                if (activeRoute != PausaRoutes.INTERRUPTED) {
                    navController.navigate(PausaRoutes.INTERRUPTED) {
                        popUpTo(PausaRoutes.TODAY) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }

            SessionState.FINALIZING, SessionState.ANALYZING -> {
                if (activeRoute != PausaRoutes.PROCESSING) {
                    navController.navigate(PausaRoutes.PROCESSING) {
                        launchSingleTop = true
                    }
                }
            }

            SessionState.REVIEW -> {
                val reportId = analysisState.lastReportSessionId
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

            SessionState.IDLE -> {
                if (shouldRecoverToConfig) {
                    if (!navController.popBackStack(PausaRoutes.SESSION_CONFIG, inclusive = false)) {
                        navController.navigate(PausaRoutes.SESSION_CONFIG) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                }
            }

            else -> Unit
        }
    }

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
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
            ) {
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
                    val prepModel = manifests.firstOrNull { it.installState == ModelInstallState.INSTALLED }
                        ?: manifests.firstOrNull()
                    PreparationScreen(
                        state = PreparationUiState(
                            model = prepModel,
                            allowModelDownload = false,
                            errorMessage = modelManagementState.errorMessage,
                            micPermission = micPermissionState,
                            useAcousticOnly = useAcousticOnlyInPrep,
                            reduceMotion = prefs.reduceMotion,
                        ),
                        onDownloadModel = {
                            prepModel?.let(launchModelImport)
                        },
                        onImportLocalModel = {
                            prepModel?.let(launchModelImport)
                        },
                        onRetryModel = {
                            prepModel?.let(launchModelImport)
                        },
                        onUseAcousticOnly = {
                            useAcousticOnlyInPrep = true
                            orchestrator.dismissModelFeedback()
                        },
                        onRequestMicPermission = onRequestMicPermission,
                        onOpenSettings = onOpenAppSettings,
                        onContinue = {
                            orchestrator.completeOnboarding()
                            navController.navigate(PausaRoutes.TODAY) {
                                popUpTo(PausaRoutes.ONBOARDING) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }

                // S03 — Hoje (tab raiz)
                composable(PausaRoutes.TODAY) {
                    TodayScreen(
                        state = TodayUiState(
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

                // S04 — Configurar sessão
                composable(PausaRoutes.SESSION_CONFIG) {
                    var pendingStartAfterPermission by rememberSaveable { mutableStateOf(false) }

                    LaunchedEffect(micPermissionGrantTick, micPermissionState) {
                        if (pendingStartAfterPermission && micPermissionState == MicPermissionState.GRANTED) {
                            pendingStartAfterPermission = false
                            orchestrator.startSession(
                                durationSec = prefs.defaultDurationSec,
                                bpm = prefs.metronomeBpm,
                                metronomeEnabled = prefs.metronomeEnabled,
                                topic = currentTopic.takeIf { it.isNotBlank() },
                            )
                            navController.navigate(PausaRoutes.SESSION_RUN)
                        }
                    }

                    SessionConfigScreen(
                        config = SessionConfigState(
                            durationSec = prefs.defaultDurationSec,
                            topic = currentTopic,
                            goal = activeGoal,
                            metronomeEnabled = prefs.metronomeEnabled,
                            metronomeBpm = prefs.metronomeBpm,
                            reduceMotion = prefs.reduceMotion,
                            isAcousticOnly = isAcousticOnlyMode,
                            micPermissionBlocked = micPermissionState == MicPermissionState.PERMANENTLY_DENIED,
                        ),
                        onSelectDuration = { sec -> orchestrator.updateDuration(sec) },
                        onTopicChange = { topic -> orchestrator.setCurrentTopic(topic) },
                        onOpenGoal = { showGoalPicker = true },
                        onOpenMetronome = { navController.navigate(PausaRoutes.METRONOME) },
                        onOpenAppSettings = onOpenAppSettings,
                        onStartSession = {
                            when (micPermissionState) {
                                MicPermissionState.PERMANENTLY_DENIED -> {
                                    pendingStartAfterPermission = false
                                    onOpenAppSettings()
                                }
                                MicPermissionState.DENIED -> {
                                    pendingStartAfterPermission = true
                                    onRequestMicPermission()
                                }
                                MicPermissionState.GRANTED -> {
                                    pendingStartAfterPermission = false
                                    orchestrator.startSession(
                                        durationSec = prefs.defaultDurationSec,
                                        bpm = prefs.metronomeBpm,
                                        metronomeEnabled = prefs.metronomeEnabled,
                                        topic = currentTopic.takeIf { it.isNotBlank() },
                                    )
                                    navController.navigate(PausaRoutes.SESSION_RUN)
                                }
                            }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }

                // S05 — Ensaio / Pausado (imersiva, sem PausaBottomBar)
                composable(PausaRoutes.SESSION_RUN) {
                    var showExitConfirmDialog by remember { mutableStateOf(false) }

                    LaunchedEffect(controllerSnapshot.state) {
                        if (controllerSnapshot.state != SessionState.RECORDING &&
                            controllerSnapshot.state != SessionState.USER_PAUSED
                        ) {
                            showExitConfirmDialog = false
                        }
                    }

                    val returnToSessionConfig: () -> Unit = {
                        if (navController.currentBackStackEntry?.destination?.route == PausaRoutes.SESSION_RUN) {
                            if (!navController.popBackStack(PausaRoutes.SESSION_CONFIG, inclusive = false)) {
                                navController.navigate(PausaRoutes.SESSION_CONFIG) {
                                    popUpTo(PausaRoutes.TODAY) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }

                    val discardAndReturnToday: () -> Unit = {
                        orchestrator.discardCurrentSession()
                        navController.navigate(PausaRoutes.TODAY) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = true }
                        }
                    }

                    BackHandler {
                        when (controllerSnapshot.state) {
                            SessionState.IDLE, SessionState.PREPARING, SessionState.COUNTDOWN -> {
                                orchestrator.cancelCountdown()
                                returnToSessionConfig()
                            }
                            SessionState.RECORDING, SessionState.USER_PAUSED -> {
                                showExitConfirmDialog = true
                            }
                            else -> {
                                returnToSessionConfig()
                            }
                        }
                    }
                    SessionRunScreen(
                        uiState = SessionRunUiState(
                            state = controllerSnapshot.state,
                            countdownSec = controllerSnapshot.countdownRemainingSec,
                            elapsedActiveMs = controllerSnapshot.durationActiveMs,
                            durationLimitSec = controllerSnapshot.durationLimitSec,
                            levelNormalized = controllerSnapshot.currentLevelNormalized,
                            amplitudes = controllerSnapshot.recentAmplitudes,
                            metronomeEnabled = controllerSnapshot.metronomeEnabled,
                            metronomeBpm = controllerSnapshot.bpm,
                            reduceMotion = prefs.reduceMotion,
                            pulseTick = controllerSnapshot.pulseTick,
                            microphoneActive = controllerSnapshot.state == SessionState.RECORDING,
                            isAcousticOnly = isAcousticOnlyMode,
                            topic = controllerSnapshot.topic,
                            interruptionReason = controllerSnapshot.interruptionReason,
                        ),
                        onCancelCountdown = {
                            orchestrator.cancelCountdown()
                            returnToSessionConfig()
                        },
                        onPause = { orchestrator.pauseSession() },
                        onResume = { orchestrator.resumeSession() },
                        onStop = {
                            orchestrator.stopAndAnalyze()
                        },
                        onDiscard = discardAndReturnToday,
                    )

                    if (showExitConfirmDialog &&
                        (controllerSnapshot.state == SessionState.RECORDING ||
                            controllerSnapshot.state == SessionState.USER_PAUSED)
                    ) {
                        AlertDialog(
                            onDismissRequest = { showExitConfirmDialog = false },
                            containerColor = PausaColors.SurfaceElevated,
                            titleContentColor = PausaColors.TextPrimary,
                            textContentColor = PausaColors.TextSecondary,
                            title = {
                                Text(
                                    text = "Sair do ensaio?",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            },
                            text = {
                                Text(
                                    text = "Escolha se deseja continuar o ensaio, encerrar para analisar ou descartar esta gravação.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            confirmButton = {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.End,
                                ) {
                                    TextButton(
                                        onClick = { showExitConfirmDialog = false },
                                        modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                                    ) {
                                        Text(
                                            text = "Continuar",
                                            color = PausaColors.TextPrimary,
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            showExitConfirmDialog = false
                                            orchestrator.stopAndAnalyze()
                                        },
                                        modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                                    ) {
                                        Text(
                                            text = "Encerrar e analisar",
                                            color = PausaColors.MintAccent,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            showExitConfirmDialog = false
                                            discardAndReturnToday()
                                        },
                                        modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                                    ) {
                                        Text(
                                            text = "Descartar",
                                            color = PausaColors.CoralError,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                // S06 — Metrônomo silencioso
                composable(PausaRoutes.METRONOME) {
                    MetronomeScreen(
                        initialBpm = prefs.metronomeBpm,
                        initialEnabled = prefs.metronomeEnabled,
                        initialReduceMotion = prefs.reduceMotion,
                        onApply = { bpm, enabled, reduceMotion ->
                            orchestrator.updateMetronome(bpm, enabled, reduceMotion)
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() },
                    )
                }

                // S07 — Processando / Análise local
                composable(PausaRoutes.PROCESSING) {
                    BackHandler {
                        orchestrator.discardCurrentSession()
                        navController.navigate(PausaRoutes.TODAY) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = true }
                        }
                    }
                    ProcessingScreen(
                        progress = analysisState.progress,
                        activeStage = analysisState.activeStage,
                        statusMessage = analysisState.statusMessage,
                        onUseAcousticOnly = {
                            orchestrator.switchToAcousticOnlyDuringAnalysis()
                        },
                        onKeepIncomplete = {
                            orchestrator.keepIncompleteDuringAnalysis()
                            navController.navigate(PausaRoutes.TODAY) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = true }
                            }
                        },
                        onDiscardSession = {
                            orchestrator.discardCurrentSession()
                            navController.navigate(PausaRoutes.TODAY) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = true }
                            }
                        },
                    )
                }

                // S08 — Resultado
                composable(
                    route = PausaRoutes.REPORT,
                    arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
                ) { entry ->
                    val sessionId = entry.arguments?.getString("sessionId").orEmpty()
                    val exitReport: () -> Unit = {
                        coroutineScope.launch {
                            orchestrator.finishReview(sessionId)
                            if (!navController.popBackStack()) {
                                navController.navigate(PausaRoutes.TODAY) {
                                    popUpTo(PausaRoutes.TODAY) { inclusive = true }
                                }
                            }
                        }
                    }
                    BackHandler(onBack = exitReport)
                    val detail by container.sessionRepository.observe(sessionId).collectAsState(initial = null)
                    detail?.let { currentDetail ->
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

                // S09 — Ouvir trecho / Revisão
                composable(
                    route = PausaRoutes.REVIEW,
                    arguments = listOf(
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
                    val detail by container.sessionRepository.observe(sessionId).collectAsState(initial = null)
                    var isSavingRevision by remember { mutableStateOf(false) }
                    DisposableEffect(Unit) {
                        onDispose { orchestrator.stopPlayback() }
                    }
                    detail?.let { currentDetail ->
                        ReviewScreen(
                            detail = currentDetail,
                            isPlaying = isPlaying,
                            playbackPositionMs = playbackPositionMs,
                            initialSelectedFillerId = fillerId,
                            onTogglePlayRange = { window ->
                                orchestrator.togglePlayRange(currentDetail, window)
                            },
                            onStopPlayback = {
                                orchestrator.stopPlayback()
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

                // S10 — Histórico (tab raiz)
                composable(PausaRoutes.HISTORY) {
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
                    val seriesList = remember(historyItems) { buildEvolutionSeries(historyItems) }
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

                // S12 — Ajustes (tab raiz)
                composable(PausaRoutes.SETTINGS) {
                    SettingsScreen(
                        state = SettingsUiState(
                            preferences = prefs,
                            availableModels = manifests,
                            appVersion = BuildConfig.VERSION_NAME,
                            flavor = BuildConfig.FLAVOR,
                            allowModelDownload = false,
                            importingModelId = modelManagementState.importingModelId,
                            modelStatusMessage = modelManagementState.statusMessage,
                            modelErrorMessage = modelManagementState.errorMessage,
                        ),
                        onDownloadOrImportModel = { model ->
                            launchModelImport(model)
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
                    DisposableEffect(Unit) {
                        onDispose { orchestrator.clearPrivacyTransientMessages() }
                    }
                    PrivacyScreen(
                        state = PrivacyUiState(
                            preferences = prefs,
                            includeTranscript = privacyExportState.includeTranscript,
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

                // S14 — Interrupção técnica
                composable(PausaRoutes.INTERRUPTED) {
                    BackHandler {
                        orchestrator.discardCurrentSession()
                        navController.navigate(PausaRoutes.TODAY) {
                            popUpTo(PausaRoutes.TODAY) { inclusive = true }
                        }
                    }
                    SessionInterruptedScreen(
                        interruptionReason = controllerSnapshot.interruptionReason,
                        elapsedActiveMs = controllerSnapshot.durationActiveMs,
                        onAnalyzePartial = {
                            orchestrator.analyzePartialInterrupted()
                            navController.navigate(PausaRoutes.PROCESSING) {
                                launchSingleTop = true
                            }
                        },
                        onDiscard = {
                            orchestrator.discardCurrentSession()
                            navController.navigate(PausaRoutes.TODAY) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = true }
                            }
                        },
                        onNewSession = {
                            orchestrator.discardCurrentSession()
                            navController.navigate(PausaRoutes.SESSION_CONFIG) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = false }
                            }
                        },
                    )
                }
            }
        }
    }
}

private suspend fun importModelFromUri(
    context: Context,
    uri: Uri,
    manifest: ModelManifest,
    orchestrator: SessionOrchestrator,
) {
    val tempFile = withContext(Dispatchers.IO) {
        runCatching {
            val stagingFile = File.createTempFile("pausa-model-import-", ".bin", context.cacheDir)
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Não foi possível abrir o arquivo selecionado.")
            input.use { source ->
                stagingFile.outputStream().use { destination ->
                    source.copyTo(destination)
                }
            }
            stagingFile
        }
    }.getOrElse { error ->
        orchestrator.reportModelError(
            error.message ?: "Não foi possível ler o arquivo selecionado.",
        )
        return
    }

    try {
        orchestrator.importLocalModel(manifest, tempFile.absolutePath)
    } finally {
        withContext(Dispatchers.IO) {
            tempFile.delete()
        }
    }
}
