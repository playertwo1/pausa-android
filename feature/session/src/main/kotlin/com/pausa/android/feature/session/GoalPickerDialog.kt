package com.pausa.android.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.GoalPreset

/** Escolha da meta de treino, aberta por S03 e S04. Tocar em uma opção aplica e fecha. */
@Composable
fun GoalPickerDialog(
    selected: GoalPreset?,
    targetWpmMin: Int,
    targetWpmMax: Int,
    isAcousticOnly: Boolean,
    onSelect: (GoalPreset?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PausaColors.SurfaceElevated,
        titleContentColor = PausaColors.TextPrimary,
        textContentColor = PausaColors.TextSecondary,
        title = { Text(text = "Escolher meta") },
        text = {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
            ) {
                Text(
                    text = "Os alvos são referências de treino, não regras de fala.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                GoalPreset.entries.forEach { preset ->
                    GoalOption(
                        title = preset.label,
                        description = goalOptionDescription(preset, targetWpmMin, targetWpmMax, isAcousticOnly),
                        isSelected = preset == selected,
                        onClick = { onSelect(preset) },
                    )
                }
                GoalOption(
                    title = "Sem meta",
                    description = "Treinar sem comparar com um alvo.",
                    isSelected = selected == null,
                    onClick = { onSelect(null) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancelar", color = PausaColors.MintAccent)
            }
        },
    )
}

@Composable
private fun GoalOption(
    title: String,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = PausaSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        RadioButton(
            selected = isSelected,
            onClick = null,
            colors =
                RadioButtonDefaults.colors(
                    selectedColor = PausaColors.MintAccent,
                    unselectedColor = PausaColors.TextSecondary,
                ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PausaColors.TextPrimary,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

@Preview
@Composable
private fun GoalPickerDialogPreview() {
    PausaTheme {
        GoalPickerDialog(
            selected = GoalPreset.PAUSE_BETWEEN_IDEAS,
            targetWpmMin = 120,
            targetWpmMax = 160,
            isAcousticOnly = true,
            onSelect = {},
            onDismiss = {},
        )
    }
}
