package com.lyricaod.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.lyricaod.presentation.aod.AodActivity
import com.lyricaod.presentation.dashboard.DashboardScreen
import com.lyricaod.presentation.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
data object DashboardRoute

@Serializable
data object SettingsRoute

@Composable
fun LyricAodNavHost() {
    val navController = rememberNavController()
    val context = LocalContext.current

    NavHost(
        navController = navController,
        startDestination = DashboardRoute
    ) {
        composable<DashboardRoute> {
            DashboardScreen(
                onOpenSettings = {
                    navController.navigate(SettingsRoute) {
                        launchSingleTop = true
                    }
                },
                onPreviewAod = {
                    context.startActivity(
                        AodActivity.createIntent(
                            context = context,
                            previewMode = true,
                            allowTurnScreenOn = false
                        )
                    )
                },
                onOpenLiveAod = {
                    context.startActivity(
                        AodActivity.createIntent(
                            context = context,
                            previewMode = false,
                            allowTurnScreenOn = false
                        )
                    )
                }
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}
