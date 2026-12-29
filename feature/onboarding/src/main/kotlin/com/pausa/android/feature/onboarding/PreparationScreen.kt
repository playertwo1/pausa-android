package com.pausa.android.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.format.formatModelSize
import com.pausa.android.core.domain.format.formatModelStateLabel
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import kotlin.math.roundToInt

/**
 * S02 — Preparação / Modelo / Permissão (SPEC §§2.1, 4.4, 7.2, 7.3).
 * Exibe tamanho real do modelo PT-BR, alternativa acústica offline (AC01),
 * retry em falha/corrupção (AC05) e permissão contextual de microfone.
 */
@Composable
fun PreparationScreen(
    state: PreparationUiState,
    onDownloadModel: () -> Unit,
    onImportLocalModel: () -> Unit,
    onRetryModel: () -> Unit,
    onUseAcousticOnly: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    onCancelImport: () -> Unit = {},
) {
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
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            Text(
                text = "Preparar o Pausa",
                style = MaterialTheme.typography.headlineLarge,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Configure o reconhecimento local em português e o acesso ao microfone.",
                style = MaterialTheme.typography.bodyLarge,
                color = PausaColors.TextSecondary,
            )
        }

        ModelPreparationCard(
            state = state,
            onDownloadModel = onDownloadModel,
            onImportLocalModel = onImportLocalModel,
            onRetryModel = onRetryModel,
            onCancelImport = onCancelImport,
            onUseAcousticOnly = onUseAcousticOnly,
        )

        MicrophonePermissionCard(
            permissionState = state.micPermission,
            onRequestMicPermission = onRequestMicPermission,
            onOpenSettings = onOpenSettings,
        )

        if (state.useAcousticOnly && !state.isModelInstalled) {
            PausaStatusBanner(
                title = "Modo somente acústico selecionado",
                message = "Você pode ensaiar sem rede e sem modelo. Pausas e tempo de fala serão medidos; transcrição e WPM ficam indisponíveis.",
                severity = BannerSeverity.INFO,
            )
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Sm))

        PausaPrimaryButton(
            text = "Continuar",
            onClick = onContinue,
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ModelPreparationCard(
    state: PreparationUiState,
    onDownloadModel: () -> Unit,
    onImportLocalModel: () -> Unit,
    onRetryModel: () -> Unit,
    onCancelImport: () -> Unit,
    onUseAcousticOnly: () -> Unit,
) {
    val model = state.model
    val installState = model?.installState ?: ModelInstallState.NOT_INSTALLED
    val isImporting = state.isImporting
    val (statusIcon, statusColor) =
        if (isImporting) {
            Icons.Outlined.CloudDownload to PausaColors.MintAccent
        } else {
            modelStateVisual(installState)
        }

    PausaCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "MODELO LOCAL PT-BR",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = model?.let { formatModelDisplayName(it.id) } ?: "Modelo de transcrição",
                        style = MaterialTheme.typography.titleMedium,
                        color = PausaColors.TextPrimary,
                    )
                    if (model != null) {
                        Text(
                            text = formatModelSize(model.sizeBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                    } else {
                        Text(
                            text = "Nenhum manifesto de modelo disponível no momento.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription =
                        if (isImporting) {
                            "Importando modelo local"
                        } else {
                            formatModelStateLabel(installState)
                        },
                    tint = statusColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text =
                        if (isImporting) {
                            when (state.importPhase) {
                                ModelImportPhase.STAGING -> "Copiando arquivo local…"
                                ModelImportPhase.VERIFYING -> "Verificando integridade…"
                                else -> "Preparando modelo…"
                            }
                        } else {
                            formatModelStateLabel(installState)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusColor,
                )
            }

            if (isImporting) {
                val progress = state.importProgress
                val stageText =
                    when (state.importPhase) {
                        ModelImportPhase.STAGING -> {
                            val pct = progress?.let { " ${(it.coerceIn(0f, 1f) * 100f).roundToInt()}%" }.orEmpty()
                            "Etapa 1 de 2 · Copiando arquivo local…$pct"
                        }
                        ModelImportPhase.VERIFYING ->
                            "Etapa 2 de 2 · Conferindo integridade do arquivo local…"
                        else ->
                            "Preparando arquivo local…"
                    }
                if (progress != null && state.importPhase == ModelImportPhase.STAGING) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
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
            } else {
                when (installState) {
                    ModelInstallState.DOWNLOADING -> {
                        val progress = state.downloadProgress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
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
                    }
                    ModelInstallState.VERIFYING -> {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = PausaColors.MintAccent,
                            trackColor = PausaColors.BorderSubtle,
                        )
                        Text(
                            text = "Conferindo tamanho e integridade do arquivo local…",
                            style = MaterialTheme.typography.bodySmall,
                            color = PausaColors.TextSecondary,
                        )
                    }
                    ModelInstallState.CORRUPT, ModelInstallState.FAILED -> {
                        PausaStatusBanner(
                            title =
                                if (installState == ModelInstallState.CORRUPT) {
                                    "Arquivo corrompido"
                                } else {
                                    "Não foi possível preparar o modelo"
                                },
                            message =
                                state.errorMessage
                                    ?: "Verifique o arquivo escolhido ou o espaço livre e tente novamente, ou siga no modo acústico.",
                            severity = BannerSeverity.ERROR,
                        )
                        PausaSecondaryButton(
                            text = "Escolher outro arquivo",
                            onClick = onRetryModel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ModelInstallState.INSTALLED -> {
                        if (!state.statusMessage.isNullOrBlank()) {
                            PausaStatusBanner(
                                title = "Modelo pronto",
                                message = state.statusMessage,
                                severity = BannerSeverity.INFO,
                            )
                        }
                    }
                    ModelInstallState.NOT_INSTALLED -> {
                        if (!state.errorMessage.isNullOrBlank()) {
                            PausaStatusBanner(
                                title = "Não foi possível importar o modelo",
                                message = state.errorMessage,
                                severity = BannerSeverity.ERROR,
                            )
                        }
                    }
                }
            }

            if (installState == ModelInstallState.NOT_INSTALLED && model != null) {
                if (state.allowModelDownload) {
                    PausaPrimaryButton(
                        text = if (isImporting) "Importando modelo…" else "Baixar modelo (${formatModelSize(model.sizeBytes)})",
                        onClick = onDownloadModel,
                        enabled = !isImporting,
                        icon = Icons.Outlined.CloudDownload,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    PausaPrimaryButton(
                        text = if (isImporting) "Importando modelo…" else "Importar modelo local",
                        onClick = onImportLocalModel,
                        enabled = !isImporting,
                        icon = Icons.Outlined.FolderOpen,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (!state.allowModelDownload &&
                installState != ModelInstallState.INSTALLED &&
                installState != ModelInstallState.DOWNLOADING &&
                installState != ModelInstallState.VERIFYING &&
                !isImporting
            ) {
                PausaSecondaryButton(
                    text = "Importar modelo local",
                    onClick = onImportLocalModel,
                    icon = Icons.Outlined.FolderOpen,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!state.isModelInstalled) {
                PausaSecondaryButton(
                    text =
                        if (state.useAcousticOnly) {
                            "Usando só análise acústica"
                        } else {
                            "Usar só análise acústica"
                        },
                    onClick = onUseAcousticOnly,
                    enabled = !state.useAcousticOnly && !isImporting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MicrophonePermissionCard(
    permissionState: MicPermissionState,
    onRequestMicPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val (icon, color) =
        when (permissionState) {
            MicPermissionState.GRANTED -> Icons.Outlined.Mic to PausaColors.MintAccent
            MicPermissionState.DENIED -> Icons.Outlined.MicOff to PausaColors.AmberWarning
            MicPermissionState.PERMANENTLY_DENIED -> Icons.Outlined.MicOff to PausaColors.CoralError
        }

    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "MICROFONE",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
            )

            Text(
                text = "Só capta áudio durante seu ensaio. Nenhum microfone fica ativo em segundo plano.",
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextPrimary,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = formatMicPermissionLabel(permissionState),
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = formatMicPermissionLabel(permissionState),
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                )
            }

            when (permissionState) {
                MicPermissionState.GRANTED -> Unit
                MicPermissionState.DENIED -> {
                    PausaSecondaryButton(
                        text = "Permitir microfone",
                        onClick = onRequestMicPermission,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                MicPermissionState.PERMANENTLY_DENIED -> {
                    Text(
                        text = "A permissão foi bloqueada no sistema. Para gravar, habilite o microfone nos ajustes do aplicativo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PausaColors.TextSecondary,
                    )
                    PausaSecondaryButton(
                        text = "Abrir Ajustes",
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun modelStateVisual(state: ModelInstallState): Pair<ImageVector, Color> =
    when (state) {
        ModelInstallState.INSTALLED -> Icons.Outlined.CheckCircle to PausaColors.MintAccent
        ModelInstallState.DOWNLOADING,
        ModelInstallState.VERIFYING,
        -> Icons.Outlined.CloudDownload to PausaColors.MintAccent
        ModelInstallState.NOT_INSTALLED -> Icons.Outlined.FolderOpen to PausaColors.TextSecondary
        ModelInstallState.CORRUPT -> Icons.Outlined.WarningAmber to PausaColors.CoralError
        ModelInstallState.FAILED -> Icons.Outlined.ErrorOutline to PausaColors.CoralError
    }

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun PreparationScreenPreview() {
    PausaTheme {
        PreparationScreen(
            state =
                PreparationUiState(
                    model =
                        ModelManifest(
                            id = "whisper-tiny-pt-q8",
                            version = "1.0.0",
                            architecture = "whisper.cpp",
                            languages = listOf("pt"),
                            url = "https://example.invalid/whisper-tiny-pt-q8.bin",
                            sha256 = "0000",
                            sizeBytes = 31_000_000L,
                            license = "MIT",
                            runtime = "whisper.cpp",
                            installState = ModelInstallState.NOT_INSTALLED,
                        ),
                    allowModelDownload = true,
                    micPermission = MicPermissionState.DENIED,
                ),
            onDownloadModel = {},
            onImportLocalModel = {},
            onRetryModel = {},
            onUseAcousticOnly = {},
            onRequestMicPermission = {},
            onOpenSettings = {},
            onContinue = {},
        )
    }
}
