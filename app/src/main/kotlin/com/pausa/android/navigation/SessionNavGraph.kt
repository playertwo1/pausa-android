package com.pausa.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.pausa.android.AppContainer
import com.pausa.android.PausaRoutes
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.feature.onboarding.MicPermissionState
import com.pausa.android.feature.session.GoalPickerDialog
import com.pausa.android.feature.session.MetronomeScreen
import com.pausa.android.feature.session.SessionConfigScreen
import com.pausa.android.feature.session.SessionConfigState
import com.pausa.android.feature.session.SessionInterruptedScreen
import com.pausa.android.feature.session.SessionRunScreen
import com.pausa.android.feature.session.SessionRunUiState

internal fun NavGraphBuilder.sessionNavGraph(
    navController: NavController,
    container: AppContainer,
    prefs: UserPreferences,
    isAcousticOnlyMode: Boolean,
    micPermissionState: MicPermissionState,
    micPermissionGrantTick: Int,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val orchestrator = container.sessionOrchestrator

    // S04 — Configurar sessão
    composable(PausaRoutes.SESSION_CONFIG) {
        val currentTopic by orchestrator.currentTopic.collectAsState()
        val activeGoal by remember(container) {
            container.goalRepository.observeActive(SessionMode.FREE_SPEECH)
        }.collectAsState(initial = null)
        var showGoalPicker by rememberSaveable { mutableStateOf(false) }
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
        SessionConfigScreen(
            config =
                SessionConfigState(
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
        val controllerSnapshot by container.sessionController.snapshot.collectAsState()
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
            navController.navigateToToday()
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
            uiState =
                SessionRunUiState(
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
            (
                controllerSnapshot.state == SessionState.RECORDING ||
                    controllerSnapshot.state == SessionState.USER_PAUSED
            )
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

    // S14 — Interrupção técnica
    composable(PausaRoutes.INTERRUPTED) {
        val controllerSnapshot by container.sessionController.snapshot.collectAsState()
        ResetToTodayBackHandler(
            onBeforeReset = { orchestrator.discardCurrentSession() },
            navController = navController,
        )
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
                navController.navigateToToday()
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
