package com.pausa.android.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaCheckboxRow
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaRadioRow
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.components.PausaSwitchRow
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences

/**
 * S13 — Privacidade e dados (SPEC §§6.2, 7.2, 7.3, 7.4, 9; AC08, AC09).
 * Controla retenção de áudio, salvamento de transcrição, exportação JSON v1
 * (opt-in explícito, áudio nunca incluído) e exclusão total em duas etapas.
 */
@Composable
fun PrivacyScreen(
    state: PrivacyUiState,
    onNavigateBack: () -> Unit,
    onSelectRetentionPolicy: (RetentionPolicy) -> Unit,
    onToggleSaveTranscriptByDefault: (Boolean) -> Unit,
    onToggleIncludeTranscript: (Boolean) -> Unit,
    onGenerateExportPreview: (includeTranscript: Boolean) -> Unit,
    onAuthorizeExport: (includeTranscript: Boolean) -> Unit,
    onDeleteAllSessions: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissExportFeedback: () -> Unit = {},
    onDismissDeleteFeedback: () -> Unit = {},
) {
    // 0 = fechado, 1 = primeira confirmação, 2 = confirmação final definitiva
    var deleteConfirmationStep by rememberSaveable { mutableIntStateOf(0) }
    var previewedIncludeTranscript by remember(state.exportPreviewJson) {
        mutableStateOf(state.includeTranscript)
    }
    var previewInvalidated by remember(state.exportPreviewJson) {
        mutableStateOf(false)
    }
    val effectivePreviewJson =
        state.exportPreviewJson?.takeUnless {
            previewInvalidated || state.includeTranscript != previewedIncludeTranscript
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                    vertical = PausaSpacing.Md,
                ),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        // Cabeçalho com botão voltar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(PausaSpacing.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Voltar para ajustes",
                    tint = PausaColors.TextPrimary,
                )
            }
            Text(
                text = "Privacidade e dados",
                style = MaterialTheme.typography.headlineMedium,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }

        // Selo informativo offline (estático, sem liveRegion)
        PausaStatusBanner(
            title = "Operação local",
            message = OFFLINE_BADGE_LABEL,
            severity = BannerSeverity.INFO,
        )

        // Seção: Retenção de áudio
        RetentionSection(
            selected = state.preferences.retentionPolicy,
            onSelect = onSelectRetentionPolicy,
        )

        // Seção: Transcrição padrão
        TranscriptDefaultSection(
            saveTranscriptByDefault = state.preferences.saveTranscriptByDefault,
            onToggle = onToggleSaveTranscriptByDefault,
        )

        // Seção: Exportar resumo (JSON v1) — AC09
        ExportSection(
            includeTranscript = state.includeTranscript,
            exportPreviewJson = effectivePreviewJson,
            isGeneratingPreview = state.isGeneratingPreview,
            statusMessage = state.exportStatusMessage ?: state.statusMessage,
            errorMessage = state.exportErrorMessage ?: state.errorMessage,
            onDismissFeedback = onDismissExportFeedback,
            onToggleIncludeTranscript = { checked ->
                previewInvalidated = true
                onToggleIncludeTranscript(checked)
            },
            onGenerateExportPreview = {
                onGenerateExportPreview(state.includeTranscript)
            },
            onAuthorizeExport = { onAuthorizeExport(state.includeTranscript) },
        )

        // Seção: Exclusão de dados — AC08
        DeleteDataSection(
            isDeletingAll = state.isDeletingAll,
            statusMessage = state.deleteStatusMessage,
            errorMessage = state.deleteErrorMessage,
            onDismissFeedback = onDismissDeleteFeedback,
            onRequestDeleteAll = { deleteConfirmationStep = 1 },
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Sm))
    }

    if (deleteConfirmationStep == 1) {
        AlertDialog(
            onDismissRequest = { deleteConfirmationStep = 0 },
            containerColor = PausaColors.SurfaceElevated,
            titleContentColor = PausaColors.TextPrimary,
            textContentColor = PausaColors.TextSecondary,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = null,
                    tint = PausaColors.CoralError,
                )
            },
            title = {
                Text(
                    text = "Apagar todas as sessões?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = DELETE_ALL_CONFIRM_MESSAGE,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmationStep = 0 },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(text = "Cancelar", color = PausaColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { deleteConfirmationStep = 2 },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(text = "Continuar", color = PausaColors.CoralError)
                }
            },
        )
    } else if (deleteConfirmationStep == 2) {
        AlertDialog(
            onDismissRequest = { deleteConfirmationStep = 0 },
            containerColor = PausaColors.SurfaceElevated,
            titleContentColor = PausaColors.CoralError,
            textContentColor = PausaColors.TextPrimary,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = null,
                    tint = PausaColors.CoralError,
                )
            },
            title = {
                Text(
                    text = "Confirmar exclusão definitiva",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = DELETE_ALL_STEP_TWO_MESSAGE,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmationStep = 1 },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(text = "Voltar", color = PausaColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmationStep = 0
                        onDeleteAllSessions()
                    },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(text = "Apagar tudo", color = PausaColors.CoralError)
                }
            },
        )
    }
}

@Composable
private fun RetentionSection(
    selected: RetentionPolicy,
    onSelect: (RetentionPolicy) -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = PausaColors.MintAccent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Retenção de áudio",
                    style = MaterialTheme.typography.titleMedium,
                    color = PausaColors.TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                RetentionPolicy.entries.forEachIndexed { index, policy ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = PausaSpacing.BorderWidth,
                            color = PausaColors.BorderSubtle,
                        )
                    }
                    PausaRadioRow(
                        title = policy.labelPtBr(),
                        subtitle = policy.descriptionPtBr(),
                        selected = policy == selected,
                        onClick = { onSelect(policy) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptDefaultSection(
    saveTranscriptByDefault: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        PausaSwitchRow(
            title = "Salvar transcrição por padrão",
            subtitle = "Desligado por padrão. Quando ativado, o texto revisável é salvo criptografado neste aparelho.",
            checked = saveTranscriptByDefault,
            onCheckedChange = onToggle,
        )
    }
}

@Composable
private fun ExportSection(
    includeTranscript: Boolean,
    exportPreviewJson: String?,
    isGeneratingPreview: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onDismissFeedback: () -> Unit,
    onToggleIncludeTranscript: (Boolean) -> Unit,
    onGenerateExportPreview: () -> Unit,
    onAuthorizeExport: () -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = PausaColors.MintAccent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Exportar resumo (JSON v1)",
                    style = MaterialTheme.typography.titleMedium,
                    color = PausaColors.TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
            }

            PausaStatusBanner(
                title = "Atenção ao compartilhar",
                message = EXPORT_IRREVERSIBLE_WARNING,
                severity = BannerSeverity.WARNING,
            )

            Text(
                text = AUDIO_NEVER_EXPORTED_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )

            PausaCheckboxRow(
                title = INCLUDE_TRANSCRIPT_LABEL,
                checked = includeTranscript,
                onCheckedChange = onToggleIncludeTranscript,
            )

            if (exportPreviewJson != null) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(
                                color = PausaColors.Background,
                                shape = RoundedCornerShape(PausaSpacing.Sm),
                            ).horizontalScroll(rememberScrollState())
                            .padding(PausaSpacing.Sm),
                ) {
                    Text(
                        text = exportPreviewJson,
                        style =
                            MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        color = PausaColors.TextPrimary,
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Não foi possível exportar",
                    message = errorMessage,
                    severity = BannerSeverity.ERROR,
                    liveRegion = LiveRegionMode.Assertive,
                    onDismiss = onDismissFeedback,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Exportação pronta",
                    message = statusMessage,
                    severity = BannerSeverity.INFO,
                    liveRegion = LiveRegionMode.Polite,
                    onDismiss = onDismissFeedback,
                )
            }

            PausaSecondaryButton(
                text = if (isGeneratingPreview) "Gerando prévia…" else "Gerar prévia",
                onClick = onGenerateExportPreview,
                enabled = !isGeneratingPreview,
                modifier = Modifier.fillMaxWidth(),
            )

            PausaPrimaryButton(
                text = "Autorizar e exportar",
                onClick = onAuthorizeExport,
                enabled = !exportPreviewJson.isNullOrBlank(),
                icon = Icons.Outlined.Download,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DeleteDataSection(
    isDeletingAll: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onDismissFeedback: () -> Unit,
    onRequestDeleteAll: () -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = null,
                    tint = PausaColors.CoralError,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Exclusão de dados",
                    style = MaterialTheme.typography.titleMedium,
                    color = PausaColors.CoralError,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Text(
                text = DELETE_ALL_CONFIRM_MESSAGE,
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )

            if (!errorMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Não foi possível apagar",
                    message = errorMessage,
                    severity = BannerSeverity.ERROR,
                    liveRegion = LiveRegionMode.Assertive,
                    onDismiss = onDismissFeedback,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Dados removidos",
                    message = statusMessage,
                    severity = BannerSeverity.INFO,
                    liveRegion = LiveRegionMode.Polite,
                    onDismiss = onDismissFeedback,
                )
            }

            PausaSecondaryButton(
                text = if (isDeletingAll) "Apagando…" else "Apagar todas as sessões",
                onClick = onRequestDeleteAll,
                enabled = !isDeletingAll,
                isDestructive = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun PrivacyScreenPreview() {
    PausaTheme {
        PrivacyScreen(
            state =
                PrivacyUiState(
                    preferences =
                        UserPreferences(
                            retentionPolicy = RetentionPolicy.HOURS_24,
                            saveTranscriptByDefault = false,
                        ),
                    includeTranscript = false,
                    exportPreviewJson =
                        """
                        {
                          "schemaVersion": 1,
                          "type": "pausa.session.completed"
                        }
                        """.trimIndent(),
                ),
            onNavigateBack = {},
            onSelectRetentionPolicy = {},
            onToggleSaveTranscriptByDefault = {},
            onToggleIncludeTranscript = {},
            onGenerateExportPreview = {},
            onAuthorizeExport = {},
            onDeleteAllSessions = {},
        )
    }
}
