package com.pausa.android.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing

enum class PausaDialogActionTone {
    PRIMARY,
    NEUTRAL,
    DESTRUCTIVE,
}

data class PausaDialogAction(
    val label: String,
    val onClick: () -> Unit,
    val tone: PausaDialogActionTone = PausaDialogActionTone.NEUTRAL,
    val enabled: Boolean = true,
)

/**
 * Diálogo de ação acessível (gate G8): corpo rolável e ações empilhadas verticalmente
 * em largura total com altura mínima de 48dp para suportar escala de fonte de 200% sem corte.
 */
@Composable
fun PausaActionDialog(
    title: String,
    message: String,
    actions: List<PausaDialogAction>,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PausaActionDialog(
        title = title,
        actions = actions,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        body = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
        },
    )
}

@Composable
fun PausaActionDialog(
    title: String,
    actions: List<PausaDialogAction>,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        containerColor = PausaColors.SurfaceElevated,
        titleContentColor = PausaColors.TextPrimary,
        textContentColor = PausaColors.TextSecondary,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = PausaColors.TextPrimary,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                content = body,
            )
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                actions.forEach { action ->
                    when (action.tone) {
                        PausaDialogActionTone.PRIMARY -> {
                            PausaPrimaryButton(
                                text = action.label,
                                onClick = action.onClick,
                                enabled = action.enabled,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PausaDialogActionTone.NEUTRAL -> {
                            PausaSecondaryButton(
                                text = action.label,
                                onClick = action.onClick,
                                enabled = action.enabled,
                                isDestructive = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PausaDialogActionTone.DESTRUCTIVE -> {
                            PausaSecondaryButton(
                                text = action.label,
                                onClick = action.onClick,
                                enabled = action.enabled,
                                isDestructive = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
    )
}
