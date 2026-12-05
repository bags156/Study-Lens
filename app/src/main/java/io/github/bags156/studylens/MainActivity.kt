package io.github.bags156.studylens

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import io.github.bags156.studylens.ui.AppRoot
import io.github.bags156.studylens.ui.LocalInk
import io.github.bags156.studylens.ui.StudyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep the screen on while you study with the camera up.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            StudyTheme {
                Surface(Modifier.fillMaxSize(), color = LocalInk.current.bg) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) { AppRoot() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ModelSetup.refresh(this)
    }

    override fun onStart() {
        super.onStart()
        KeepWarm.shown(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) KeepWarm.left(this)
    }
}
