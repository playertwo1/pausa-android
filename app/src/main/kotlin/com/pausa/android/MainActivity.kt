package com.pausa.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.feature.onboarding.MicPermissionState

/**
 * Activity principal do Pausa (SPEC §3.1, §9, AC04).
 *
 * - Solicita `RECORD_AUDIO` just-in-time via [ActivityResultContracts.RequestPermission].
 * - Observa `Lifecycle.Event.ON_STOP` para interromper captura imediatamente ao sair do app (AC04).
 * - Compartilha o resumo JSON autorizado em S13 via `Intent.ACTION_SEND` (Share Sheet).
 */
class MainActivity : ComponentActivity() {
    private val micPermissionState = mutableStateOf(MicPermissionState.DENIED)
    private var permissionRequestedOnce = false

    private val requestMicPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            permissionRequestedOnce = true
            micPermissionState.value = resolveMicPermissionState(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as PausaApplication).container
        refreshMicPermissionState()

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> refreshMicPermissionState()
                    Lifecycle.Event.ON_STOP -> {
                        if (!isChangingConfigurations) {
                            container.sessionOrchestrator.onAppBackgrounded()
                        }
                    }
                    else -> Unit
                }
            },
        )

        setContent {
            val sessionSnapshot by container.sessionController.snapshot.collectAsState()
            val keepScreenOn =
                sessionSnapshot.state == SessionState.COUNTDOWN ||
                    sessionSnapshot.state == SessionState.RECORDING ||
                    sessionSnapshot.state == SessionState.USER_PAUSED
            DisposableEffect(keepScreenOn) {
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            PausaTheme {
                PausaNavHost(
                    container = container,
                    micPermissionState = micPermissionState.value,
                    onRequestMicPermission = {
                        requestMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onOpenAppSettings = {
                        val intent =
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                        startActivity(intent)
                    },
                    onShareJson = { json ->
                        val shareIntent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "Resumo de sessão Pausa (JSON)")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                        startActivity(Intent.createChooser(shareIntent, "Exportar resumo Pausa"))
                    },
                )
            }
        }
    }

    private fun refreshMicPermissionState() {
        val granted =
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        micPermissionState.value = resolveMicPermissionState(granted)
    }

    private fun resolveMicPermissionState(granted: Boolean): MicPermissionState {
        if (granted) return MicPermissionState.GRANTED
        val shouldShowRationale =
            ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.RECORD_AUDIO,
            )
        return if (permissionRequestedOnce && !shouldShowRationale) {
            MicPermissionState.PERMANENTLY_DENIED
        } else {
            MicPermissionState.DENIED
        }
    }
}
