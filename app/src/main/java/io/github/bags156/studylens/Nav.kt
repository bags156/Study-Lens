package io.github.bags156.studylens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Screen { Live, Settings, History }

object Nav {
    var screen by mutableStateOf(Screen.Live)
}
