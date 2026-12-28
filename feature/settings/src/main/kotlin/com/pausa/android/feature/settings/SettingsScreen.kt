package com.pausa.android.feature.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaActionDialog
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaDialogAction
import com.pausa.android.core.design.components.PausaDialogActionTone
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.components.PausaSwitchRow
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.format.formatModelSize
import com.pausa.android.core.domain.format.formatModelStateLabel
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.UserPreferences
import kotlin.math.roundToInt

/**
 * S12 — Ajustes (SPEC §§4.4, 7.2, 7.3, 9).
 * Organiza modelo de voz local, metrônomo, acessibilidade, privacidade e licenças.
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onDownloadOrImportModel: (ModelManifest) -> Unit,
    onRemoveModel: (ModelManifest) -> Unit,
    onOpenMetronome: () -> Unit,
    onToggleReduceMotion: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectActiveModel: (String?) -> Unit = {},
    onDismissModelFeedback: () -> Unit = {},
    onCancelImport: () -> Unit = {},
) {
    var pendingRemoveModelId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingRemoveModel =
        remember(state.availableModels, pendingRemoveModelId) {
            pendingRemoveModelId?.let { id -> state.availableModels.firstOrNull { it.id == id } }
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                    vertical = PausaSpacing.Lg,
                ),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        Text(
            text = "Ajustes",
            style = MaterialTheme.typography.headlineLarge,
            color = PausaColors.TextPrimary,
            modifier = Modifier.semantics { heading() },
        )

        // Seção: Modelo de voz
        VoiceModelSection(
            state = state,
            onDownloadOrImportModel = onDownloadOrImportModel,
            onSelectActiveModel = onSelectActiveModel,
            onRequestRemoveModel = { model -> pendingRemoveModelId = model.id },
            onDismissModelFeedback = onDismissModelFeedback,
            onCancelImport = onCancelImport,
        )

        // Seção: Metrônomo
        MetronomeSection(
            bpm = state.preferences.metronomeBpm,
            enabled = state.preferences.metronomeEnabled,
            onOpenMetronome = onOpenMetronome,
        )

        // Seção: Acessibilidade
        AccessibilitySection(
            reduceMotion = state.preferences.reduceMotion,
            onToggleReduceMotion = onToggleReduceMotion,
        )

        // Seção: Privacidade e dados
        PrivacySection(
            retentionLabel = state.preferences.retentionPolicy.labelPtBr(),
            saveTranscriptByDefault = state.preferences.saveTranscriptByDefault,
            onOpenPrivacy = onOpenPrivacy,
        )

        // Seção: Sobre e licenças
        AboutSection(
            appVersion = state.appVersion,
            flavor = state.flavor,
            allowModelDownload = state.allowModelDownload,
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Sm))
    }

    pendingRemoveModel?.let { modelToRemove ->
        PausaActionDialog(
            title = "Remover modelo?",
            message =
                "O arquivo local de ${formatModelDisplayName(modelToRemove.id)} " +
                    "(${formatModelSize(modelToRemove.sizeBytes)}) será apagado deste aparelho.",
            onDismissRequest = { pendingRemoveModelId = null },
            actions =
                listOf(
                    PausaDialogAction(
                        label = "Cancelar",
                        tone = PausaDialogActionTone.NEUTRAL,
                        onClick = { pendingRemoveModelId = null },
                    ),
                    PausaDialogAction(
                        label = "Remover",
                        tone = PausaDialogActionTone.DESTRUCTIVE,
                        onClick = {
                            pendingRemoveModelId = null
                            onRemoveModel(modelToRemove)
                        },
                    ),
                ),
        )
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PausaColors.MintAccent,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = PausaColors.TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun VoiceModelSection(
    state: SettingsUiState,
    onDownloadOrImportModel: (ModelManifest) -> Unit,
    onSelectActiveModel: (String?) -> Unit,
    onRequestRemoveModel: (ModelManifest) -> Unit,
    onDismissModelFeedback: () -> Unit,
    onCancelImport: () -> Unit,
) {
    val anyImporting = state.isAnyModelImporting
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md)) {
            SectionHeader(icon = Icons.Outlined.Memory, title = "Modelo de voz")

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "ATIVO AGORA",
                    style = MaterialTheme.typography.labelSmall,
                    color = PausaColors.TextSecondary,
                )
                Text(
                    text = state.activeModelLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color =
                        if (state.activeModel != null) {
                            PausaColors.MintAccent
                        } else {
                            PausaColors.TextPrimary
                        },
                )
            }

            if (!state.modelErrorMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Erro no modelo local",
                    message = state.modelErrorMessage,
                    severity = BannerSeverity.ERROR,
                    liveRegion = LiveRegionMode.Assertive,
                    onDismiss = onDismissModelFeedback,
                )
            }

            if (!state.modelStatusMessage.isNullOrBlank()) {
                PausaStatusBanner(
                    title = "Modelo atualizado",
                    message = state.modelStatusMessage,
                    severity = BannerSeverity.INFO,
                    liveRegion = LiveRegionMode.Polite,
                    onDismiss = onDismissModelFeedback,
                )
            }

            if (state.availableModels.isEmpty()) {
                Text(
                    text = "Nenhum modelo disponível no catálogo local. Você pode usar o modo acústico sem transcrição.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                )
            } else {
                state.availableModels.forEachIndexed { index, model ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = PausaSpacing.BorderWidth,
                            color = PausaColors.BorderSubtle,
                        )
                    }
                    val isThisRowImporting =
                        state.importingModelId == model.id ||
                            model.installState == ModelInstallState.VERIFYING
                    ModelManifestRow(
                        model = model,
                        inUse = isModelInUse(model, state.preferences.activeModelId),
                        removable = canRemoveModel(model, state.preferences.activeModelId),
                        allowDownload = state.allowModelDownload,
                        isThisRowImporting = isThisRowImporting,
                        isAnyModelImporting = anyImporting,
                        importPhase = if (isThisRowImporting) state.importPhase else ModelImportPhase.IDLE,
                        importProgress = if (isThisRowImporting) state.importProgress else null,
                        onDownloadOrImport = { onDownloadOrImportModel(model) },
                        onCancelImport = onCancelImport,
                        onActivate = { onSelectActiveModel(model.id) },
                        onDeactivate = { onSelectActiveModel(null) },
                        onRemove = { onRequestRemoveModel(model) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelManifestRow(
    model: ModelManifest,
    inUse: Boolean,
    removable: Boolean,
    allowDownload: Boolean,
    isThisRowImporting: Boolean,
    isAnyModelImporting: Boolean,
    importPhase: ModelImportPhase,
    importProgress: Float?,
    onDownloadOrImport: () -> Unit,
    onCancelImport: () -> Unit,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit,
    onRemove: () -> Unit,
) {
    val stackActions = LocalDensity.current.fontScale >= 1.5f
    val actionImportLabel =
        when {
            isThisRowImporting -> "Importando modelo…"
            allowDownload -> "Baixar modelo"
            else -> "Importar modelo local"
        }
    val showImport =
        model.installState == ModelInstallState.NOT_INSTALLED ||
            model.installState == ModelInstallState.CORRUPT ||
            model.installState == ModelInstallState.FAILED
    val showToggleActive = model.installState == ModelInstallState.INSTALLED
    val showRemove = model.installState != ModelInstallState.NOT_INSTALLED

    Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = formatModelDisplayName(model.id),
                    style = MaterialTheme.typography.titleSmall,
                    color = PausaColors.TextPrimary,
                )
                Text(
                    text = "${formatModelSize(model.sizeBytes)} • ${formatModelStateLabel(model.installState)}",
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        when (model.installState) {
                            ModelInstallState.INSTALLED -> PausaColors.MintAccent
                            ModelInstallState.CORRUPT,
                            ModelInstallState.FAILED,
                            -> PausaColors.CoralError
                            else -> PausaColors.TextSecondary
                        },
                )
                Text(
                    text = "Licença ${model.license}",
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
            if (inUse) {
                Text(
                    text = "Em uso",
                    style = MaterialTheme.typography.labelSmall,
                    color = PausaColors.MintAccent,
                    modifier = Modifier.padding(start = PausaSpacing.Sm),
                )
            }
        }

        if (isThisRowImporting) {
            val stageText =
                when (importPhase) {
                    ModelImportPhase.STAGING -> {
                        val pct = importProgress?.let { " ${(it.coerceIn(0f, 1f) * 100f).roundToInt()}%" }.orEmpty()
                        "Copiando arquivo local…$pct"
                    }
                    ModelImportPhase.VERIFYING -> "Verificando integridade do arquivo local…"
                    else -> "Preparando arquivo local…"
                }
            if (importProgress != null && importPhase == ModelImportPhase.STAGING) {
                LinearProgressIndicator(
                    progress = { importProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = PausaColors.MintAccent,
                    trackColor = PausaColors.BorderSubtle,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = PausaColors.MintAccent,
                    trackColor = PausaColors.BorderSubtle,
                )
            }
            Text(
                text = stageText,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
            PausaSecondaryButton(
                text = "Cancelar",
                onClick = onCancelImport,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (stackActions) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                if (showImport) {
                    PausaSecondaryButton(
                        text = actionImportLabel,
                        onClick = onDownloadOrImport,
                        enabled = !isAnyModelImporting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showToggleActive) {
                    PausaSecondaryButton(
                        text = if (inUse) "Desativar" else "Usar este modelo",
                        onClick = if (inUse) onDeactivate else onActivate,
                        enabled = !isAnyModelImporting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showRemove) {
                    PausaSecondaryButton(
                        text = "Remover",
                        onClick = onRemove,
                        enabled = removable && !isAnyModelImporting,
                        isDestructive = removable,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                if (showImport) {
                    PausaSecondaryButton(
                        text = actionImportLabel,
                        onClick = onDownloadOrImport,
                        enabled = !isAnyModelImporting,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showToggleActive) {
                    PausaSecondaryButton(
                        text = if (inUse) "Desativar" else "Usar este modelo",
                        onClick = if (inUse) onDeactivate else onActivate,
                        enabled = !isAnyModelImporting,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showRemove) {
                    PausaSecondaryButton(
                        text = "Remover",
                        onClick = onRemove,
                        enabled = removable && !isAnyModelImporting,
                        isDestructive = removable,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (inUse) {
            Text(
                text = "Desative este modelo antes de removê-lo.",
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun MetronomeSection(
    bpm: Int,
    enabled: Boolean,
    onOpenMetronome: () -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            SectionHeader(icon = Icons.Outlined.Timer, title = "Metrônomo")
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = PausaSpacing.MinTouchTarget)
                        .clickable(role = Role.Button, onClick = onOpenMetronome),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$bpm BPM padrão",
                        style = MaterialTheme.typography.bodyLarge,
                        color = PausaColors.TextPrimary,
                    )
                    Text(
                        text = if (enabled) "Pulso visual ligado • sem som" else "Pulso visual desligado",
                        style = MaterialTheme.typography.bodySmall,
                        color = PausaColors.TextSecondary,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Abrir configurações do metrônomo",
                    tint = PausaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun AccessibilitySection(
    reduceMotion: Boolean,
    onToggleReduceMotion: (Boolean) -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            SectionHeader(icon = Icons.Outlined.AccessibilityNew, title = "Acessibilidade")
            PausaSwitchRow(
                title = "Reduzir movimento",
                subtitle = "Substitui a expansão dos anéis por um indicador discreto.",
                checked = reduceMotion,
                onCheckedChange = onToggleReduceMotion,
            )
            Text(
                text = ACCESSIBILITY_SUPPORT_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun PrivacySection(
    retentionLabel: String,
    saveTranscriptByDefault: Boolean,
    onOpenPrivacy: () -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            SectionHeader(icon = Icons.Outlined.PrivacyTip, title = "Privacidade e dados")
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = PausaSpacing.MinTouchTarget)
                        .clickable(role = Role.Button, onClick = onOpenPrivacy),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Retenção: $retentionLabel",
                        style = MaterialTheme.typography.bodyLarge,
                        color = PausaColors.TextPrimary,
                    )
                    Text(
                        text =
                            if (saveTranscriptByDefault) {
                                "Salvar transcrição por padrão: ligado"
                            } else {
                                "Salvar transcrição por padrão: desligado"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = PausaColors.TextSecondary,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Abrir privacidade e dados",
                    tint = PausaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun AboutSection(
    appVersion: String,
    flavor: String,
    allowModelDownload: Boolean,
) {
    val stackKeyValues = LocalDensity.current.fontScale >= 1.5f
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            SectionHeader(icon = Icons.Outlined.Info, title = "Sobre e licenças")

            AboutKeyValueRow(
                label = "Versão",
                value = appVersion,
                stacked = stackKeyValues,
            )

            AboutKeyValueRow(
                label = "Distribuição",
                value = formatFlavorLabel(flavor, allowModelDownload),
                stacked = stackKeyValues,
            )

            HorizontalDivider(
                thickness = PausaSpacing.BorderWidth,
                color = PausaColors.BorderSubtle,
            )

            Text(
                text = LICENSES_SUMMARY,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )

            PausaStatusBanner(
                title = "Limite de uso",
                message = CLINICAL_DISCLAIMER,
                severity = BannerSeverity.INFO,
            )
        }
    }
}

@Composable
private fun AboutKeyValueRow(
    label: String,
    value: String,
    stacked: Boolean,
) {
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = PausaColors.TextPrimary,
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = PausaColors.TextPrimary,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SettingsScreenPreview() {
    PausaTheme {
        SettingsScreen(
            state =
                SettingsUiState(
                    preferences =
                        UserPreferences(
                            metronomeBpm = 45,
                            activeModelId = "whisper-tiny-pt",
                        ),
                    availableModels =
                        listOf(
                            ModelManifest(
                                id = "whisper-tiny-pt",
                                version = "1.0.0",
                                architecture = "Whisper tiny multilingual",
                                languages = listOf("pt"),
                                url = "https://example.invalid/whisper-tiny-pt.bin",
                                sha256 = "0000",
                                sizeBytes = 75_000_000L,
                                license = "MIT",
                                runtime = "whisper.cpp",
                                installState = ModelInstallState.INSTALLED,
                            ),
                            ModelManifest(
                                id = "whisper-base-pt",
                                version = "1.0.0",
                                architecture = "Whisper base multilingual",
                                languages = listOf("pt"),
                                url = "https://example.invalid/whisper-base-pt.bin",
                                sha256 = "1111",
                                sizeBytes = 148_000_000L,
                                license = "MIT",
                                runtime = "whisper.cpp",
                                installState = ModelInstallState.NOT_INSTALLED,
                            ),
                        ),
                    appVersion = "0.1.0",
                    flavor = "standard",
                ),
            onDownloadOrImportModel = {},
            onRemoveModel = {},
            onOpenMetronome = {},
            onToggleReduceMotion = {},
            onOpenPrivacy = {},
        )
    }
}
