package com.pausa.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavController
import com.pausa.android.PausaRoutes
import kotlinx.coroutines.launch

internal fun NavController.navigateToToday() {
    navigate(PausaRoutes.TODAY) {
        popUpTo(PausaRoutes.TODAY) { inclusive = true }
    }
}

@Composable
internal fun ResetToTodayBackHandler(
    onBeforeReset: () -> Unit,
    navController: NavController,
) {
    BackHandler {
        onBeforeReset()
        navController.navigateToToday()
    }
}

@Composable
internal fun SuspendResetToTodayBackHandler(
    onBeforeReset: suspend () -> Unit,
    navController: NavController,
) {
    val coroutineScope = rememberCoroutineScope()
    BackHandler {
        coroutineScope.launch {
            onBeforeReset()
            navController.navigateToToday()
        }
    }
}
