package com.pausa.android.feature.report

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.SessionKeyUnavailableReason

/**
 * Estado explícito de carregamento para S08 (Relatório) e S09 (Revisão).
 */
@Composable
fun SessionDetailLoadingScreen(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PausaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = PausaSpacing.ScreenHorizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Carregando dados da sessão" },
                color = PausaColors.MintAccent,
                trackColor = PausaColors.BorderSubtle,
                strokeWidth = 4.dp,
                strokeCap = StrokeCap.Round,
            )
            Text(
                text = "Carregando sessão...",
                style = MaterialTheme.typography.bodyLarge,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

/**
 * Tela de recuperação explícita quando a sessão solicitada não existe ou foi removida.
 */
@Composable
fun SessionDetailNotFoundScreen(
    onReturnToToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PausaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Lg),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                Text(
                    text = "Sessão indisponível",
                    style = MaterialTheme.typography.headlineLarge,
                    color = PausaColors.TextPrimary,
                )
                Text(
                    text = "Não foi possível localizar esta gravação neste aparelho.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PausaColors.TextSecondary,
                )
            }

            PausaStatusBanner(
                title = "Sessão não encontrada",
                message = "Esta sessão pode ter sido excluída ou ainda não foi salva localmente.",
                severity = BannerSeverity.WARNING,
            )
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Lg))

        PausaPrimaryButton(
            text = "Voltar para Hoje",
            onClick = onReturnToToday,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Tela de recuperação explícita quando a chave do Android Keystore está indisponível
 * ou invalidada e impede a leitura do texto criptografado da sessão.
 */
@Composable
fun SessionDetailKeyUnavailableScreen(
    reason: SessionKeyUnavailableReason,
    onReturnToToday: () -> Unit,
    onDeleteSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    val reasonMessage = keyUnavailableReasonMessagePtBr(reason)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PausaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Lg),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                Text(
                    text = "Dados criptografados ilegíveis",
                    style = MaterialTheme.typography.headlineLarge,
                    color = PausaColors.TextPrimary,
                )
                Text(
                    text = "Por proteção local, o texto desta sessão não pôde ser descriptografado.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PausaColors.TextSecondary,
                )
            }

            PausaStatusBanner(
                title = "Não foi possível ler o texto criptografado",
                message = reasonMessage,
                severity = BannerSeverity.ERROR,
            )

            PausaStatusBanner(
                title = "Privacidade preservada neste aparelho",
                message = "As chaves locais do Android Keystore não são copiadas para a nuvem. Você pode voltar para Hoje ou remover esta sessão ilegível.",
                severity = BannerSeverity.INFO,
            )
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Lg))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            PausaPrimaryButton(
                text = "Voltar para Hoje",
                onClick = onReturnToToday,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = "Excluir sessão",
                onClick = { showDeleteConfirm = true },
                isDestructive = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = PausaColors.SurfaceElevated,
            titleContentColor = PausaColors.TextPrimary,
            textContentColor = PausaColors.TextSecondary,
            title = {
                Text(
                    text = "Excluir sessão ilegível?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "Esta ação remove permanentemente os registros e o áudio local desta sessão.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteSession()
                    },
                ) {
                    Text(
                        text = "Excluir",
                        color = PausaColors.CoralError,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(
                        text = "Cancelar",
                        color = PausaColors.TextSecondary,
                    )
                }
            },
        )
    }
}

fun keyUnavailableReasonMessagePtBr(reason: SessionKeyUnavailableReason): String = when (reason) {
    SessionKeyUnavailableReason.KEY_INVALIDATED ->
        "A chave do Android Keystore foi invalidada permanentemente. O texto criptografado desta sessão não pode mais ser recuperado."
    SessionKeyUnavailableReason.AUTHENTICATION_FAILED ->
        "A verificação de integridade dos dados criptografados falhou. O conteúdo pode estar corrompido ou cifrado com outra chave."
    SessionKeyUnavailableReason.KEY_UNAVAILABLE ->
        "O Android Keystore está indisponível no momento para descriptografar o texto desta sessão."
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionDetailKeyUnavailablePreview() {
    PausaTheme {
        SessionDetailKeyUnavailableScreen(
            reason = SessionKeyUnavailableReason.KEY_INVALIDATED,
            onReturnToToday = {},
            onDeleteSession = {},
        )
    }
}
