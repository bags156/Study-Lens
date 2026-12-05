package io.github.bags156.studylens.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.bags156.studylens.Gate
import io.github.bags156.studylens.ModelSetup
import io.github.bags156.studylens.Nav
import io.github.bags156.studylens.Prefs
import io.github.bags156.studylens.Screen
import io.github.bags156.studylens.Solver
import io.github.bags156.studylens.camera.LiveCamera
import io.github.bags156.studylens.camera.SceneWatch
import kotlinx.coroutines.delay

@Composable
fun LiveScreen() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var torch by remember { mutableStateOf(Gate.torch) }

    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    // Load Gemma as soon as it's installed, so the first question doesn't wait for it.
    LaunchedEffect(ModelSetup.ready) { if (ModelSetup.ready) Solver.warm(context) }
    LaunchedEffect(ModelSetup.downloading) {
        while (ModelSetup.downloading) {
            delay(1000)
            ModelSetup.refresh(context)
        }
    }

    val camera: @Composable (Modifier) -> Unit = { m -> CameraPane(m, granted, torch) { ask.launch(Manifest.permission.CAMERA) } }
    val controls: @Composable () -> Unit = { Controls(granted, torch) { torch = it } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            // Landscape: camera on the left, everything else on the right.
            Row(Modifier.fillMaxSize()) {
                camera(Modifier.weight(1.1f).fillMaxHeight().padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TopBar()
                    controls()
                    Content(Modifier.fillMaxWidth().weight(1f))
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                TopBar()
                camera(Modifier.fillMaxWidth().weight(if (Solver.current == null) 1f else 0.8f).padding(horizontal = 12.dp))
                controls()
                if (Solver.canAnswer && Solver.current == null) Content(Modifier.fillMaxWidth()) else Content(Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@Composable
private fun TopBar() {
    val ink = LocalInk.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Study Lens", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, maxLines = 1)
        Text(
            Prefs.exam.label,
            Modifier.padding(start = 10.dp).background(ink.card, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 13.sp,
            color = ink.mute,
            maxLines = 1,
        )
        Box(Modifier.weight(1f))
        TextButton(onClick = { Nav.screen = Screen.History }) { Text("History") }
        TextButton(onClick = { Nav.screen = Screen.Settings }) { Text("Settings") }
    }
}

@Composable
private fun CameraPane(modifier: Modifier, granted: Boolean, torch: Boolean, askCamera: () -> Unit) {
    val context = LocalContext.current
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
        if (granted) {
            LiveCamera(Modifier.fillMaxSize(), torch) { file, forced -> Solver.solve(context.applicationContext, file, forced) }
            Brackets()
        } else {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Study Lens needs the camera to read your practice questions. Frames stay on your phone.", color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = askCamera, modifier = Modifier.padding(top = 12.dp)) { Text("Allow camera") }
            }
        }
        StatusPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 12.dp, end = 12.dp))
    }
}

@Composable
private fun Controls(granted: Boolean, torch: Boolean, setTorch: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = { Gate.live = !Gate.live }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (Gate.liveState) "Pause" else "Go live", maxLines = 1)
        }
        Button(
            onClick = { Gate.requestCapture() },
            enabled = granted && Solver.canAnswer && !Solver.busy,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) { Text("Solve now", maxLines = 1) }
        OutlinedButton(onClick = { setTorch(!torch) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (torch) "Light off" else "Light", maxLines = 1)
        }
    }
}

/** The answer, the model setup, or a hint, under (or beside) the camera. */
@Composable
private fun Content(modifier: Modifier) {
    val ink = LocalInk.current
    val current = Solver.current
    when {
        !Solver.canAnswer -> Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { ModelPanel() }
        current != null -> Box(modifier.verticalScroll(rememberScrollState())) { AnswerCard(current, Prefs.quiz) }
        else -> Text(
            if (Prefs.autoSolve) "Point at a practice question and hold steady. The answer appears here."
            else "Point at a practice question and tap Solve now.",
            modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
            color = ink.mute,
            fontSize = 15.sp,
        )
    }
}

/** Viewfinder corners, drawn over the preview. */
@Composable
private fun Brackets() {
    Canvas(Modifier.fillMaxSize().padding(18.dp)) {
        val l = 26.dp.toPx()
        val w = 3.dp.toPx()
        val c = Color.White.copy(alpha = 0.85f)
        val (x0, y0, x1, y1) = listOf(0f, 0f, size.width, size.height)
        listOf(
            Triple(Offset(x0, y0), 1f, 1f),
            Triple(Offset(x1, y0), -1f, 1f),
            Triple(Offset(x0, y1), 1f, -1f),
            Triple(Offset(x1, y1), -1f, -1f),
        ).forEach { (p, dx, dy) ->
            drawLine(c, p, Offset(p.x + dx * l, p.y), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(c, p, Offset(p.x, p.y + dy * l), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun StatusPill(modifier: Modifier) {
    val status = Solver.status
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status) {
        if (status is Solver.Status.Note) {
            delay(5000)
            Solver.dismissNote()
        }
        while (status is Solver.Status.Reading) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val text = when {
        !Solver.canAnswer -> "Set up Gemma 4 below to start"
        status is Solver.Status.Reading -> {
            val secs = ((now - status.sinceMs) / 1000).coerceAtLeast(0)
            if (status.firstLoad) "Loading Gemma 4, then working it out… ${secs}s" else "${status.phase}… ${secs}s"
        }
        status is Solver.Status.Note -> status.message
        Solver.warming -> "Loading Gemma 4… (only when the app starts)"
        !Gate.liveState -> "Paused. Tap Solve now, or Go live."
        !Prefs.autoSolve -> "Tap Solve now when the question is in view"
        else -> when (Gate.scene) {
            SceneWatch.State.Moving, SceneWatch.State.Settling -> "Hold steady on a question"
            SceneWatch.State.Blank -> "Point at a question"
            SceneWatch.State.SamePage -> if (Solver.current != null) "Answered. Move to the next question." else "Hold steady on a question"
            SceneWatch.State.Ready -> "Reading…"
        }
    }
    Text(
        text,
        modifier.background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
        color = Color.White,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
    )
}
