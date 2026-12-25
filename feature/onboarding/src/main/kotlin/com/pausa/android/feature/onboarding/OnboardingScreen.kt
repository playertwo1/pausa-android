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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaPulseRings
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme

/**
 * S01 — Onboarding local (SPEC §§2.1, 7.2, 7.3).
 * Sem login e sem nuvem obrigatória.
 */
@Composable
fun OnboardingScreen(
    onContinue: () -> Unit,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                    vertical = PausaSpacing.Lg,
                ),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Pausa.",
                style = MaterialTheme.typography.displayLarge,
                color = PausaColors.TextPrimary,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { heading() },
            )

            Spacer(modifier = Modifier.height(PausaSpacing.Xl))

            PausaPulseRings(
                bpm = 45,
                active = true,
                paused = false,
                reduceMotion = reduceMotion,
                pulseTick = 1L,
                modifier = Modifier.size(196.dp),
            )

            Spacer(modifier = Modifier.height(PausaSpacing.Xl))

            Text(
                text = "Fale com clareza, no seu ritmo.",
                style = MaterialTheme.typography.headlineMedium,
                color = PausaColors.TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(PausaSpacing.Sm))

            Text(
                text = "Três minutos. Uma mudança por vez.",
                style = MaterialTheme.typography.bodyLarge,
                color = PausaColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = PausaSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
        ) {
            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Privacidade local",
                        tint = PausaColors.MintAccent,
                        modifier =
                            Modifier
                                .padding(top = 2.dp)
                                .size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Áudio fica no aparelho",
                            style = MaterialTheme.typography.titleSmall,
                            color = PausaColors.TextPrimary,
                        )
                        Text(
                            text = "Processamento local, sem login e sem nuvem obrigatória. Você decide o que salvar ou apagar.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                    }
                }
            }

            PausaPrimaryButton(
                text = "Começar",
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun OnboardingScreenPreview() {
    PausaTheme {
        OnboardingScreen(onContinue = {})
    }
}
