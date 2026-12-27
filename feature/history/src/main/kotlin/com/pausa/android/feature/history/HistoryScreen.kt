package com.pausa.android.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.format.formatModeLabel
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import kotlin.math.roundToInt

/**
 * S10 — Histórico (SPEC §§7.2, 7.3, 7.4 e AC08).
 *
 * Lista sessões locais filtradas por período e modo, apresenta estado vazio honesto,
 * permite abrir o relatório de cada sessão e excluir com diálogo explícito de confirmação.
 */
@Composable
fun HistoryScreen(
    items: List<HistoryItemUi>,
    selectedPeriod: HistoryPeriodFilter,
    onSelectPeriod: (HistoryPeriodFilter) -> Unit,
    onOpenReport: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenEvolution: () -> Unit,
    modifier: Modifier = Modifier,
    selectedMode: SessionMode = SessionMode.FREE_SPEECH,
    nowUtcMs: Long = System.currentTimeMillis(),
    isLoading: Boolean = false,
) {
    var pendingDeleteSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDelete =
        remember(items, pendingDeleteSessionId) {
            pendingDeleteSessionId?.let { id -> items.firstOrNull { it.session.id == id } }
        }

    val filteredItems =
        remember(items, selectedPeriod, selectedMode, nowUtcMs) {
            filterHistoryItems(
                items = items,
                periodFilter = selectedPeriod,
                modeFilter = selectedMode,
                nowUtcMs = nowUtcMs,
            )
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding),
    ) {
        Spacer(modifier = Modifier.height(PausaSpacing.Lg))

        Text(
            text = "Histórico",
            style = MaterialTheme.typography.headlineLarge,
            color = PausaColors.TextPrimary,
            modifier = Modifier.semantics { heading() },
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Md))

        // Filtros por período e badge informativo do modo
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HistoryPeriodFilter.entries.forEach { period ->
                    HistoryFilterChip(
                        label = period.label,
                        isSelected = period == selectedPeriod,
                        onClick = { onSelectPeriod(period) },
                    )
                }
            }
            HistoryModeBadge(label = formatModeLabel(selectedMode))
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Md))

        when {
            isLoading -> {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = PausaColors.MintAccent,
                        modifier =
                            Modifier.semantics {
                                contentDescription = "Carregando histórico"
                            },
                    )
                }
            }

            items.isEmpty() -> {
                EmptyHistoryState(
                    message = "Nenhuma sessão salva ainda.",
                    hint = "Suas sessões locais aparecerão aqui após o primeiro ensaio.",
                    modifier = Modifier.weight(1f),
                )
            }

            filteredItems.isEmpty() -> {
                EmptyHistoryState(
                    message = "Nenhuma sessão neste período.",
                    hint = "Altere o filtro para \"Todos\" para visualizar sessões anteriores.",
                    modifier = Modifier.weight(1f),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = PausaSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    items(
                        items = filteredItems,
                        key = { it.session.id },
                    ) { item ->
                        HistorySessionRow(
                            item = item,
                            onClick = { onOpenReport(item.session.id) },
                            onRequestDelete = { pendingDeleteSessionId = item.session.id },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Sm))

        PausaPrimaryButton(
            text = "Ver evolução",
            onClick = onOpenEvolution,
            enabled = !isLoading && items.isNotEmpty(),
            icon = Icons.Outlined.ShowChart,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Md))
    }

    pendingDelete?.let { itemToDelete ->
        val dateText = formatHistoryDate(itemToDelete.session.createdAtUtcMs)
        val durationText = formatDurationMsMmSs(itemToDelete.session.durationActiveMs)
        AlertDialog(
            onDismissRequest = { pendingDeleteSessionId = null },
            containerColor = PausaColors.SurfaceElevated,
            titleContentColor = PausaColors.TextPrimary,
            textContentColor = PausaColors.TextSecondary,
            title = {
                Text(
                    text = "Excluir sessão?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "A sessão de $dateText ($durationText) e os dados associados serão removidos deste aparelho.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteSessionId = null },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(
                        text = "Cancelar",
                        color = PausaColors.TextPrimary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteSessionId = null
                        onDeleteSession(itemToDelete.session.id)
                    },
                    modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(
                        text = "Excluir",
                        color = PausaColors.CoralError,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
        )
    }
}

@Composable
private fun HistoryModeBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        color = PausaColors.SurfaceElevated,
        border = BorderStroke(PausaSpacing.BorderWidth, PausaColors.BorderSubtle),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PausaSpacing.Md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = PausaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HistoryFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) PausaColors.MintSubtleContainer else PausaColors.Surface
    val contentColor = if (isSelected) PausaColors.MintAccent else PausaColors.TextSecondary
    val borderColor = if (isSelected) PausaColors.MintAccent.copy(alpha = 0.5f) else PausaColors.BorderSubtle

    Surface(
        modifier =
            Modifier
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .selectable(
                    selected = isSelected,
                    role = Role.Tab,
                    onClick = onClick,
                ),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        color = containerColor,
        border = BorderStroke(PausaSpacing.BorderWidth, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PausaSpacing.Md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HistorySessionRow(
    item: HistoryItemUi,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val dateLabel = formatHistoryDate(item.session.createdAtUtcMs)
    val durationLabel = formatDurationMsMmSs(item.session.durationActiveMs)
    val modeText = formatModeLabel(item.session.mode)
    val wpm = item.wpmGlobal
    val isAcoustic = wpm == null || item.isAcousticOnly
    val metricLabel =
        if (isAcoustic) {
            "Só acústico"
        } else {
            "${wpm.roundToInt()} WPM"
        }

    val rowDescription =
        if (isAcoustic) {
            "Sessão de $dateLabel, $modeText, duração $durationLabel, somente acústico. Toque para abrir o relatório."
        } else {
            "Sessão de $dateLabel, $modeText, duração $durationLabel, ${wpm.roundToInt()} palavras por minuto estimadas. Toque para abrir o relatório."
        }

    PausaCard(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = PausaSpacing.MinTouchTarget)
                        .clickable(role = Role.Button, onClick = onClick)
                        .semantics(mergeDescendants = true) {
                            contentDescription = rowDescription
                        },
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = PausaColors.TextPrimary,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.titleMedium,
                        color = PausaColors.TextSecondary,
                    )
                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    Text(
                        text = modeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                    )
                    if (isAcoustic) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = null,
                            tint = PausaColors.AmberWarning,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = metricLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isAcoustic) PausaColors.AmberWarning else PausaColors.MintAccent,
                    )
                }
            }

            IconButton(
                onClick = onRequestDelete,
                modifier = Modifier.size(PausaSpacing.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Excluir sessão de $dateLabel",
                    tint = PausaColors.TextSecondary,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = PausaSpacing.Xs),
            thickness = 0.dp,
            color = PausaColors.Surface,
        )
    }
}

@Composable
private fun EmptyHistoryState(
    message: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = PausaSpacing.Xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = null,
            tint = PausaColors.TextSecondary,
            modifier = Modifier.size(36.dp),
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Md))
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            color = PausaColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Xs))
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = PausaColors.TextSecondary,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun HistoryScreenPreview() {
    val now = 1_766_500_000_000L
    val sample =
        listOf(
            HistoryItemUi(
                session =
                    Session(
                        id = "1",
                        createdAtUtcMs = now - 86_400_000L,
                        mode = SessionMode.FREE_SPEECH,
                        durationActiveMs = 180_000L,
                        status = SessionStatus.SAVED,
                        modelId = "whisper-base-q5",
                        metricsVersion = "1.0.0",
                        qualityState = QualityState.GOOD,
                    ),
                wpmGlobal = 142.0,
                pauseMedianMs = 950.0,
                isAcousticOnly = false,
            ),
            HistoryItemUi(
                session =
                    Session(
                        id = "2",
                        createdAtUtcMs = now - 3 * 86_400_000L,
                        mode = SessionMode.FREE_SPEECH,
                        durationActiveMs = 120_000L,
                        status = SessionStatus.SAVED,
                        modelId = null,
                        metricsVersion = "1.0.0",
                        qualityState = QualityState.GOOD,
                        isAcousticOnly = true,
                    ),
                wpmGlobal = null,
                pauseMedianMs = 1_100.0,
                isAcousticOnly = true,
            ),
        )

    PausaTheme {
        HistoryScreen(
            items = sample,
            selectedPeriod = HistoryPeriodFilter.DAYS_30,
            onSelectPeriod = {},
            onOpenReport = {},
            onDeleteSession = {},
            onOpenEvolution = {},
            nowUtcMs = now,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun HistoryScreenEmptyPreview() {
    PausaTheme {
        HistoryScreen(
            items = emptyList(),
            selectedPeriod = HistoryPeriodFilter.DAYS_30,
            onSelectPeriod = {},
            onOpenReport = {},
            onDeleteSession = {},
            onOpenEvolution = {},
        )
    }
}
