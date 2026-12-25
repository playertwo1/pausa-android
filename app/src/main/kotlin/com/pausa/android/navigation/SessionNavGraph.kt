package com.pausa.android.navigation

import androidx.activity.compose.BackHandler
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
    onRequestMicPermission: () -> Unit,
) {
    val orchestrator = container.sessionOrchestrator

    // S04 — Configurar sessão
    composable(PausaRoutes.SESSION_CONFIG) {
        val currentTopic by orchestrator.currentTopic.collectAsState()
        val activeGoal by remember(container) {
            container.goalRepository.observeActive(SessionMode.FREE_SPEECH)
        }.collectAsState(initial = null)
        var showGoalPicker by rememberSaveable { mutableStateOf(false) }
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
