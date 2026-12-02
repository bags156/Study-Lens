package io.github.bags156.studylens.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import io.github.bags156.studylens.Nav
import io.github.bags156.studylens.Screen

@Composable
fun AppRoot() {
    BackHandler(enabled = Nav.screen != Screen.Live) { Nav.screen = Screen.Live }
    when (Nav.screen) {
        Screen.Live -> LiveScreen()
        Screen.Settings -> SettingsScreen()
        Screen.History -> HistoryScreen()
    }
}
