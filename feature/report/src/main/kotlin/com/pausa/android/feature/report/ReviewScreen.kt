package com.pausa.android.feature.report

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaActionDialog
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaDialogAction
import com.pausa.android.core.design.components.PausaDialogActionTone
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import kotlinx.coroutines.flow.StateFlow

sealed interface ReviewSaveState {
    data object Idle : ReviewSaveState

    data object Saving : ReviewSaveState

    data class Error(
        val message: String,
    ) : ReviewSaveState
}

private val FillerOverridesSaver: Saver<Map<String, FillerState>, ArrayList<String>> =
    Saver(
        save = { map ->
            ArrayList(map.entries.map { (id, state) -> "$id:${state.name}" })
        },
        restore = { list ->
            buildMap {
                list.forEach { encoded ->
                    val sep = encoded.lastIndexOf(':')
                    if (sep > 0) {
                        val id = encoded.substring(0, sep)
                        val stateName = encoded.substring(sep + 1)
                        runCatching { FillerState.valueOf(stateName) }
                            .getOrNull()
                            ?.let { state -> put(id, state) }
                    }
                }
            }
        },
    )

/**
 * S09 — Ouvir trecho e revisão (SPEC §2.1, §5.1, §7.2–7.4, AC07).
 */
@Composable
fun ReviewScreen(
    detail: SessionDetail,
    onSaveRevision: (editedText: String, updatedFillers: List<FillerEvent>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    playbackPositionMs: Long = 0L,
    playbackPositionMsFlow: StateFlow<Long>? = null,
    playbackErrorMessage: String? = null,
    initialSelectedFillerId: String? = null,
    saveState: ReviewSaveState = ReviewSaveState.Idle,
    onDismissSaveError: () -> Unit = {},
    onTogglePlayRange: (PlaybackWindow) -> Unit = {},
    onRetryPlayback: ((PlaybackWindow) -> Unit)? = null,
    onStopPlayback: () -> Unit = {},
) {
    var fillerOverrides by rememberSaveable(
        detail.session.id,
        detail.latestTranscript?.id,
        stateSaver = FillerOverridesSaver,
    ) {
        mutableStateOf(emptyMap())
    }
    val localFillers =
        remember(detail.fillers, fillerOverrides) {
            if (fillerOverrides.isEmpty()) {
                detail.fillers
            } else {
                detail.fillers.map { filler ->
                    val overrideState = fillerOverrides[filler.id]
                    if (overrideState != null && overrideState != filler.state) {
                        filler.copy(state = overrideState, source = FillerSource.USER)
                    } else {
                        filler
                    }
                }
            }
        }
    var selectedFillerId by rememberSaveable(detail.session.id, initialSelectedFillerId) {
        mutableStateOf(
            initialSelectedFillerId
                ?: detail.fillers.firstOrNull()?.id,
        )
    }
    val initialText = detail.latestTranscript?.rawText.orEmpty()
    var editedText by rememberSaveable(detail.latestTranscript?.id, initialText) {
        mutableStateOf(initialText)
    }
    var showDiscardDialog by rememberSaveable(detail.session.id) {
        mutableStateOf(false)
    }

    val isSaving = saveState is ReviewSaveState.Saving
    val hasUnsavedChanges =
        editedText != initialText ||
            detail.fillers.zip(localFillers).any { (orig, current) -> orig.state != current.state }

    val handleExitRequest: () -> Unit = {
        when {
            isSaving -> Unit
            hasUnsavedChanges -> showDiscardDialog = true
            else -> onBack()
        }
    }

    BackHandler(enabled = hasUnsavedChanges || isSaving) {
        handleExitRequest()
    }

    val selectedFiller = localFillers.firstOrNull { it.id == selectedFillerId }
    val timestampQuality =
        remember(detail, selectedFiller) {
            resolveTimestampQualityForFiller(detail, selectedFiller)
        }
    val approxLabel = timestampQuality.approxLabelOrNull()

    val window =
        remember(selectedFiller, detail.session.durationActiveMs) {
            val start = selectedFiller?.startMs ?: 0L
            val end = selectedFiller?.endMs ?: detail.session.durationActiveMs.coerceAtMost(15_000L)
            computePlaybackWindow(
                startMs = start,
                endMs = end,
                marginMs = 2_000L,
                totalDurationMs = detail.session.durationActiveMs.takeIf { it > 0L },
            )
        }

    val hasAudio = detail.audioAsset != null
    val stackControls = LocalDensity.current.fontScale >= 1.5f
    val canSave = !isSaving && canSaveRevision(editedText, detail.latestTranscript)

    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        containerColor = PausaColors.Background,
        bottomBar = {
            Surface(
                color = PausaColors.Surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                ) {
                    HorizontalDivider(
                        thickness = PausaSpacing.BorderWidth,
                        color = PausaColors.BorderSubtle,
                    )
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                                    vertical = PausaSpacing.Sm,
                                ),
                        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                    ) {
                        if (saveState is ReviewSaveState.Error) {
                            PausaStatusBanner(
                                title = "Não foi possível salvar a revisão",
                                message = saveState.message,
                                severity = BannerSeverity.ERROR,
                                liveRegion = LiveRegionMode.Assertive,
                                onDismiss = onDismissSaveError,
                            )
                        }

                        if (hasUnsavedChanges && !isSaving) {
                            Text(
                                text = "Alterações não salvas",
                                style = MaterialTheme.typography.labelSmall,
                                color = PausaColors.AmberWarning,
                            )
                        }

                        if (isSaving) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = PausaSpacing.MinTouchTarget),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = PausaColors.MintAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.size(PausaSpacing.Sm))
                                Text(
                                    text = "Salvando revisão…",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PausaColors.TextPrimary,
                                )
                            }
                        } else {
                            PausaPrimaryButton(
                                text =
                                    if (saveState is ReviewSaveState.Error) {
                                        "Tentar salvar novamente"
                                    } else {
                                        "Salvar revisão"
                                    },
                                onClick = { onSaveRevision(editedText, localFillers) },
                                enabled = canSave,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(PausaColors.Background)
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
        ) {
            // Cabeçalho com intervalo e rótulo de precisão
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                IconButton(
                    onClick = handleExitRequest,
                    enabled = !isSaving,
                    modifier = Modifier.size(PausaSpacing.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Voltar ao relatório",
                        tint = PausaColors.TextPrimary,
                    )
                }
                Text(
                    text = "Ouvir trecho",
                    style = MaterialTheme.typography.headlineLarge,
                    color = PausaColors.TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    Text(
                        text = "${formatDurationMsMmSs(window.startMs)} – ${formatDurationMsMmSs(window.endMs)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PausaColors.MintAccent,
                    )
                    if (approxLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PausaColors.AmberSubtleContainer,
                            border =
                                BorderStroke(
                                    PausaSpacing.BorderWidth,
                                    PausaColors.AmberWarning.copy(alpha = 0.45f),
                                ),
                        ) {
                            Text(
                                text = approxLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = PausaColors.AmberWarning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Player do trecho ou aviso de áudio não retido
            if (!hasAudio) {
                PausaStatusBanner(
                    title = "Áudio não retido neste aparelho — apenas texto disponível",
                    message = "Você ainda pode revisar a transcrição e confirmar ou rejeitar candidatos a muletas.",
                    severity = BannerSeverity.WARNING,
                )
            }

            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                    if (stackControls) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                        ) {
                            PausaPrimaryButton(
                                text = if (isPlaying) "Pausar" else "Reproduzir",
                                onClick = { onTogglePlayRange(window) },
                                enabled = hasAudio && !isSaving,
                                icon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (hasAudio) "Trecho com margem de 2 s" else "Player indisponível",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (hasAudio) PausaColors.TextPrimary else PausaColors.TextSecondary,
                                )
                                Text(
                                    text = "${formatDurationMsMmSs(window.startMs)} até ${formatDurationMsMmSs(window.endMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PausaColors.TextSecondary,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
                        ) {
                            PausaPrimaryButton(
                                text = if (isPlaying) "Pausar" else "Reproduzir",
                                onClick = { onTogglePlayRange(window) },
                                enabled = hasAudio && !isSaving,
                                icon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasAudio) "Trecho com margem de 2 s" else "Player indisponível",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (hasAudio) PausaColors.TextPrimary else PausaColors.TextSecondary,
                                )
                                Text(
                                    text = "${formatDurationMsMmSs(window.startMs)} até ${formatDurationMsMmSs(window.endMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PausaColors.TextSecondary,
                                )
                            }
                        }
                    }

                    if (hasAudio && window.durationMs > 0L) {
                        PlaybackProgressBar(
                            window = window,
                            playbackPositionMsFlow = playbackPositionMsFlow,
                            fallbackPositionMs = playbackPositionMs,
                        )
                    }

                    if (!playbackErrorMessage.isNullOrBlank()) {
                        PausaStatusBanner(
                            title = "Não foi possível reproduzir o trecho",
                            message = playbackErrorMessage,
                            severity = BannerSeverity.ERROR,
                        )
                        PausaSecondaryButton(
                            text = "Tentar novamente",
                            onClick = { (onRetryPlayback ?: onTogglePlayRange)(window) },
                            enabled = hasAudio && !isSaving,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Lista de candidatos a muletas selecionáveis
            if (localFillers.isNotEmpty()) {
                PausaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                        Text(
                            text = "CANDIDATOS A MULETAS",
                            style = MaterialTheme.typography.labelMedium,
                            color = PausaColors.TextSecondary,
                            modifier = Modifier.semantics { heading() },
                        )
                        localFillers.forEach { filler ->
                            val isSelected = filler.id == selectedFiller?.id
                            SelectableFillerRow(
                                filler = filler,
                                isSelected = isSelected,
                                onClick = {
                                    if (!isSaving && selectedFillerId != filler.id) {
                                        selectedFillerId = filler.id
                                        onStopPlayback()
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Ações de classificação do candidato selecionado (AC07)
            if (selectedFiller != null) {
                PausaCard(
                    modifier = Modifier.fillMaxWidth(),
                    elevated = true,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                        Text(
                            text = "“${selectedFiller.label}” é uma muleta?",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PausaColors.TextPrimary,
                        )
                        Text(
                            text = "Estado atual: ${selectedFiller.state.displayLabelPtBr()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = PausaColors.TextSecondary,
                        )
                        if (stackControls) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                            ) {
                                PausaPrimaryButton(
                                    text = "Confirmar muleta",
                                    onClick = {
                                        fillerOverrides = fillerOverrides + (selectedFiller.id to FillerState.CONFIRMED)
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PausaSecondaryButton(
                                    text = "Não é muleta (Rejeitar)",
                                    onClick = {
                                        fillerOverrides = fillerOverrides + (selectedFiller.id to FillerState.REJECTED)
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                            ) {
                                PausaPrimaryButton(
                                    text = "Confirmar muleta",
                                    onClick = {
                                        fillerOverrides = fillerOverrides + (selectedFiller.id to FillerState.CONFIRMED)
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.weight(1f),
                                )
                                PausaSecondaryButton(
                                    text = "Não é muleta (Rejeitar)",
                                    onClick = {
                                        fillerOverrides = fillerOverrides + (selectedFiller.id to FillerState.REJECTED)
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Editor de transcrição local (preservando revisão original no histórico)
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                Text(
                    text = "Transcrição local (editável)",
                    style = MaterialTheme.typography.labelMedium,
                    color = PausaColors.TextSecondary,
                    modifier = Modifier.semantics { heading() },
                )
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { if (!isSaving) editedText = it },
                    enabled = !isSaving,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = PausaColors.TextPrimary),
                    placeholder = {
                        Text(
                            text = "Nenhuma transcrição disponível para edição.",
                            color = PausaColors.TextSecondary,
                        )
                    },
                    shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = PausaColors.Surface,
                            unfocusedContainerColor = PausaColors.Surface,
                            focusedBorderColor = PausaColors.MintAccent,
                            unfocusedBorderColor = PausaColors.BorderSubtle,
                            cursorColor = PausaColors.MintAccent,
                        ),
                )
                Text(
                    text = "A versão original permanece preservada no histórico. Salvar cria uma nova revisão marcada como editada pelo usuário.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Xs))
        }
    }

    if (showDiscardDialog) {
        PausaActionDialog(
            title = "Descartar alterações?",
            message = "Você tem edições não salvas na transcrição ou na classificação de muletas. Se sair agora, essas alterações serão perdidas.",
            onDismissRequest = { showDiscardDialog = false },
            actions =
                listOf(
                    PausaDialogAction(
                        label = "Continuar editando",
                        tone = PausaDialogActionTone.NEUTRAL,
                        onClick = { showDiscardDialog = false },
                    ),
                    PausaDialogAction(
                        label = "Descartar",
                        tone = PausaDialogActionTone.DESTRUCTIVE,
                        onClick = {
                            showDiscardDialog = false
                            onBack()
                        },
                    ),
                ),
        )
    }
}

@Composable
internal fun PlaybackProgressBar(
    window: PlaybackWindow,
    playbackPositionMsFlow: StateFlow<Long>?,
    fallbackPositionMs: Long,
    modifier: Modifier = Modifier,
) {
    val positionMsState = playbackPositionMsFlow?.collectAsState()
    LinearProgressIndicator(
        progress = {
            computePlaybackProgress(
                playbackPositionMs = positionMsState?.value ?: fallbackPositionMs,
                window = window,
            )
        },
        modifier =
            modifier
                .fillMaxWidth()
                .height(6.dp),
        color = PausaColors.MintAccent,
        trackColor = PausaColors.BorderSubtle,
        strokeCap = StrokeCap.Round,
    )
}

internal fun computePlaybackProgress(
    playbackPositionMs: Long,
    window: PlaybackWindow,
): Float {
    if (window.durationMs <= 0L) return 0f
    return ((playbackPositionMs - window.startMs).toFloat() / window.durationMs.toFloat())
        .coerceIn(0f, 1f)
}

@Composable
private fun SelectableFillerRow(
    filler: FillerEvent,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (isSelected) PausaColors.MintAccent else PausaColors.BorderSubtle
    val containerColor = if (isSelected) PausaColors.MintSubtleContainer else PausaColors.Background
    val stateColor =
        when (filler.state) {
            FillerState.CONFIRMED, FillerState.MANUAL -> PausaColors.MintAccent
            FillerState.CANDIDATE -> PausaColors.AmberWarning
            FillerState.REJECTED -> PausaColors.TextSecondary
        }

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .semantics { selected = isSelected }
                .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(PausaSpacing.BorderWidth, borderColor),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "“${filler.label}”",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = PausaColors.TextPrimary,
                )
                val timeLabel =
                    if (filler.startMs != null) {
                        formatDurationMsMmSs(filler.startMs!!)
                    } else {
                        "sem tempo exato"
                    }
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
            Text(
                text = filler.state.displayLabelPtBr(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = stateColor,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ReviewScreenPreview() {
    val detail =
        SessionDetail(
            session =
                Session(
                    id = "s-review",
                    createdAtUtcMs = 1_766_500_000_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 180_000L,
                    speechMs = 120_000L,
                    status = SessionStatus.REVIEW,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                ),
            audioAsset = null,
            segments = emptyList(),
            latestTranscript =
                TranscriptRevision(
                    id = "tr-1",
                    sessionId = "s-review",
                    revision = 1,
                    origin = TranscriptOrigin.ASR_AUTO,
                    rawText = "A proposta busca reduzir o prazo, né, mantendo a qualidade esperada.",
                    modelId = "local-model-example",
                    createdAtUtcMs = 1_766_500_000_000L,
                ),
            speechIntervals = emptyList(),
            metrics = emptyList(),
            fillers =
                listOf(
                    FillerEvent("f1", "s-review", "tr-1", 6, 6, 70_000L, 71_000L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                    FillerEvent("f2", "s-review", "tr-1", 10, 10, 95_000L, 96_000L, "tipo", FillerState.CONFIRMED, FillerSource.USER),
                ),
            tip = null,
        )

    PausaTheme {
        ReviewScreen(
            detail = detail,
            onSaveRevision = { _, _ -> },
            onBack = {},
        )
    }
}
