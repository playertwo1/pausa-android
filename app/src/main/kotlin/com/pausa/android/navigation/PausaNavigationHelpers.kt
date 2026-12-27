package com.pausa.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import com.pausa.android.PausaRoutes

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
