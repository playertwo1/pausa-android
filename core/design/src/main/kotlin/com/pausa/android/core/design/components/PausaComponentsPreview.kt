package com.pausa.android.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun PausaDesignPreview() {
    PausaTheme {
        Column(
            modifier =
                Modifier
                    .background(PausaColors.Background)
                    .padding(PausaSpacing.ScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
        ) {
            PausaPulseRings(
                bpm = 45,
                active = true,
                paused = false,
                reduceMotion = false,
                pulseTick = 1L,
                modifier =
                    Modifier
                        .size(160.dp)
                        .align(Alignment.CenterHorizontally),
            )
            PausaWaveformBars(
                amplitudes = listOf(0.2f, 0.5f, 0.8f, 0.4f, 0.9f, 0.3f, 0.6f, 0.25f),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(36.dp),
            )
            PausaMetricCard(
                label = "RITMO ESTIMADO",
                value = "142",
                unit = "palavras/min",
                onClickInfo = {},
            )
            PausaMetricCard(
                label = "RITMO ESTIMADO",
                value = null,
                unavailableReason = "Transcrição local indisponível nesta sessão.",
            )
            PausaStatusBanner(
                title = "Somente análise acústica",
                message = "As pausas serão medidas localmente sem transcrição.",
                severity = BannerSeverity.WARNING,
            )
            PausaPrimaryButton(
                text = "Iniciar sessão",
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = "Encerrar",
                onClick = {},
                isDestructive = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaBottomBar(
                selected = PausaTab.TODAY,
                onSelect = {},
            )
        }
    }
}
