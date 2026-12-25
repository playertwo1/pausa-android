package com.pausa.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pausa.android.core.audio.SessionControllerSnapshot
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.SessionDetail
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
    val coroutineScope = rememberCoroutineScope()
    val orchestrator = container.sessionOrchestrator

    val manifests by container.modelRepository.observeManifests().collectAsState(initial = emptyList())
    val sessions by container.sessionRepository.observeAll().collectAsState(initial = emptyList())
    val analysisState by orchestrator.analysisState.collectAsState()
    val privacyExportState by orchestrator.privacyExportState.collectAsState()
    val currentTopic by orchestrator.currentTopic.collectAsState()
    val activeGoal by remember(container) {
        container.goalRepository.observeActive(SessionMode.FREE_SPEECH)
    }.collectAsState(initial = null)
    var showGoalPicker by rememberSaveable { mutableStateOf(false) }

    val startDestination = remember {
        if (prefs.onboardingCompleted) PausaRoutes.TODAY else PausaRoutes.ONBOARDING
    }

    var useAcousticOnlyInPrep by remember { mutableStateOf(false) }
    var selectedHistoryPeriod by remember { mutableStateOf(HistoryPeriodFilter.DAYS_30) }
    var selectedEvolutionSeriesKey by remember { mutableStateOf<String?>(null) }

    // Mapeamento de detalhes para S03 (última sessão), S10 (histórico) e S11 (evolução).
    var historyItems by remember { mutableStateOf<List<HistoryItemUi>>(emptyList()) }
    var latestSessionDetail by remember { mutableStateOf<SessionDetail?>(null) }

    LaunchedEffect(sessions) {
        val loaded = sessions.map { session ->
            val detail = container.sessionRepository.observe(session.id).first()
            val wpmMetric = detail?.metrics?.firstOrNull { it.key == MetricKey.WPM_GLOBAL }
            val pauseMetric = detail?.metrics?.firstOrNull { it.key == MetricKey.PAUSE_MEDIAN_MS }
            HistoryItemUi(
                session = session,
                wpmGlobal = wpmMetric?.takeIf { it.state != MetricState.UNAVAILABLE }?.value,
                pauseMedianMs = pauseMetric?.takeIf { it.state != MetricState.UNAVAILABLE }?.value,
                isAcousticOnly = session.isAcousticOnly || wpmMetric == null || wpmMetric.state == MetricState.UNAVAILABLE,
            )
        }
        historyItems = loaded
        val latest = sessions.maxByOrNull { it.createdAtUtcMs }
        latestSessionDetail = latest?.let { container.sessionRepository.observe(it.id).first() }
    }

    // Sincroniza a tela visível com o estado ativo do controlador (incl. recriação por rotação).
    SessionRouteSynchronizer(
        snapshotFlow = container.sessionController.snapshot,
        lastReportSessionId = analysisState.lastReportSessionId,
        onSyncRoute = { sessionState, reportId ->
            val currentRoute = navController.currentBackStackEntry?.destination?.route
            when (sessionState) {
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
        },
    )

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
                .padding(innerPadding),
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
                            allowModelDownload = BuildConfig.ALLOW_MODEL_DOWNLOAD,
                            micPermission = micPermissionState,
                            useAcousticOnly = useAcousticOnlyInPrep,
                            reduceMotion = prefs.reduceMotion,
                        ),
                        onDownloadModel = {
                            // No build sem downloader remoto/NDK, mantém fallback explícito para acústico.
                            useAcousticOnlyInPrep = true
                        },
                        onImportLocalModel = {
                            useAcousticOnlyInPrep = true
                        },
                        onRetryModel = {
                            useAcousticOnlyInPrep = true
                        },
                        onUseAcousticOnly = {
                            useAcousticOnlyInPrep = true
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
                            lastSession = latestSessionDetail?.let { LastSessionSummary.fromSessionDetail(it) },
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
                    SessionConfigScreen(
                        config = SessionConfigState(
                            durationSec = prefs.defaultDurationSec,
                            topic = currentTopic,
                            goal = activeGoal,
                            metronomeEnabled = prefs.metronomeEnabled,
                            metronomeBpm = prefs.metronomeBpm,
                            reduceMotion = prefs.reduceMotion,
                            isAcousticOnly = isAcousticOnlyMode,
                        ),
                        onSelectDuration = { sec -> orchestrator.updateDuration(sec) },
                        onTopicChange = { topic -> orchestrator.setCurrentTopic(topic) },
                        onOpenGoal = { showGoalPicker = true },
                        onOpenMetronome = { navController.navigate(PausaRoutes.METRONOME) },
                        onStartSession = {
                            if (micPermissionState != MicPermissionState.GRANTED) {
                                onRequestMicPermission()
                            } else {
                                orchestrator.startSession(
                                    durationSec = prefs.defaultDurationSec,
                                    bpm = prefs.metronomeBpm,
                                    metronomeEnabled = prefs.metronomeEnabled,
                                    topic = currentTopic.takeIf { it.isNotBlank() },
                                )
                                navController.navigate(PausaRoutes.SESSION_RUN)
                            }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }

                // S05 — Ensaio / Pausado (imersiva, sem PausaBottomBar)
                composable(PausaRoutes.SESSION_RUN) {
                    val controllerSnapshot by container.sessionController.snapshot.collectAsState()
                    BackHandler {
                        when (controllerSnapshot.state) {
                            SessionState.PREPARING, SessionState.COUNTDOWN -> {
                                orchestrator.cancelCountdown()
                                navController.popBackStack()
                            }
                            SessionState.RECORDING, SessionState.USER_PAUSED -> {
                                orchestrator.stopAndAnalyze()
                                navController.navigate(PausaRoutes.PROCESSING) {
                                    launchSingleTop = true
                                }
                            }
                            else -> {
                                navController.popBackStack()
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
                            interruptionReason = controllerSnapshot.interruptionReason,
                        ),
                        onCancelCountdown = {
                            orchestrator.cancelCountdown()
                            navController.popBackStack()
                        },
                        onPause = { orchestrator.pauseSession() },
                        onResume = { orchestrator.resumeSession() },
                        onStop = {
                            orchestrator.stopAndAnalyze()
                            navController.navigate(PausaRoutes.PROCESSING) {
                                launchSingleTop = true
                            }
                        },
                    )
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
                    BackHandler {
                        coroutineScope.launch {
                            orchestrator.finishReview(sessionId)
                            navController.navigate(PausaRoutes.TODAY) {
                                popUpTo(PausaRoutes.TODAY) { inclusive = true }
                            }
                        }
                    }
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
                                    navController.navigate(PausaRoutes.TODAY) {
                                        popUpTo(PausaRoutes.TODAY) { inclusive = true }
                                    }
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
                    val isPlaying by container.audioPlayer.isPlaying.collectAsState()
                    var isSavingRevision by remember { mutableStateOf(false) }
                    detail?.let { currentDetail ->
                        ReviewScreen(
                            detail = currentDetail,
                            isPlaying = isPlaying,
                            playbackPositionMsFlow = container.audioPlayer.currentPositionMs,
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
                            allowModelDownload = BuildConfig.ALLOW_MODEL_DOWNLOAD,
                        ),
                        onDownloadOrImportModel = {
                            navController.navigate(PausaRoutes.PREPARATION)
                        },
                        onRemoveModel = { model ->
                            orchestrator.removeModel(model.id)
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
                    PrivacyScreen(
                        state = PrivacyUiState(
                            preferences = prefs,
                            includeTranscript = privacyExportState.includeTranscript,
                            exportPreviewJson = privacyExportState.exportPreviewJson,
                            isGeneratingPreview = privacyExportState.isGeneratingPreview,
                            isDeletingAll = privacyExportState.isDeletingAll,
                            statusMessage = privacyExportState.statusMessage,
                            errorMessage = privacyExportState.errorMessage,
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
                        onDeleteAllSessions = {
                            orchestrator.deleteAllSessions()
                        },
                    )
                }

                // S14 — Interrupção técnica
                composable(PausaRoutes.INTERRUPTED) {
                    val controllerSnapshot by container.sessionController.snapshot.collectAsState()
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

@Composable
internal fun SessionRouteSynchronizer(
    snapshotFlow: StateFlow<SessionControllerSnapshot>,
    lastReportSessionId: String?,
    onSyncRoute: (sessionState: SessionState, lastReportSessionId: String?) -> Unit,
) {
    val sessionStateFlow = remember(snapshotFlow) {
        snapshotFlow
            .map { it.state }
            .distinctUntilChanged()
    }
    val initialState = remember(snapshotFlow) { snapshotFlow.value.state }
    val sessionState by sessionStateFlow.collectAsState(initial = initialState)

    LaunchedEffect(sessionState, lastReportSessionId) {
        onSyncRoute(sessionState, lastReportSessionId)
    }
}
