package io.github.bags156.studylens.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bags156.studylens.KeepWarm
import io.github.bags156.studylens.ModelSetup
import io.github.bags156.studylens.Nav
import io.github.bags156.studylens.Prefs
import io.github.bags156.studylens.Screen
import io.github.bags156.studylens.ai.Exam
import io.github.bags156.studylens.ai.GemmaEngine
import io.github.bags156.studylens.ai.GemmaModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val ink = LocalInk.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        TextButton(onClick = { Nav.screen = Screen.Live }, modifier = Modifier.padding(top = 4.dp)) { Text("‹ Back") }
        Text("Settings", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 30.sp)

        if (Prefs.notice.isNotEmpty()) {
            Text(
                Prefs.notice,
                Modifier.fillMaxWidth().padding(top = 12.dp).background(ink.card, RoundedCornerShape(12.dp)).padding(12.dp),
                color = ink.red,
                fontSize = 15.sp,
            )
        }

        Heading("Exam")
        Text("Sets how questions are framed and which part of the 2025 tax sheet Gemma gets.", color = ink.mute, fontSize = 14.sp)
        Exam.entries.forEach { e ->
            Choice(e.label, Prefs.exam == e) { Prefs.updateExam(e) }
        }

        Heading("Answer with")
        Choice("Gemma 4 on this phone", Prefs.answerWith == "gemma", "Free, private, works offline. Can get hard questions wrong.") {
            Prefs.updateAnswerWith("gemma")
        }
        Choice(
            "Gemini",
            Prefs.answerWith == "gemini",
            if (Prefs.geminiKey.isBlank()) "Needs your free Gemini key (below). Much more reliable; sends the page text to Google."
            else "Much more reliable. Sends the page text (and the photo if the text can't be read) to Google.",
        ) { Prefs.updateAnswerWith("gemini") }
        if (Prefs.answerWith == "gemini" && Prefs.geminiKey.isBlank()) {
            Text("Add your Gemini key below. Until then, Gemma answers.", color = ink.red, fontSize = 14.sp)
        }

        Heading("Live view")
        Toggle("Answer when I hold steady", "Off: only answer when you tap Solve now.", Prefs.autoSolve) { Prefs.updateAutoSolve(it) }
        Toggle("Let me answer first", "Hides the answer until you tap a choice.", Prefs.quiz) { Prefs.updateQuiz(it) }

        Heading("On-device model")
        ModelPanel(showChoice = true)

        Heading("Double-check with Gemini")
        GeminiPanel()

        Heading("About")
        Text(
            "Gemma 4 runs entirely on this phone. It was trained on data through January 2025, so every question also gets a " +
                "2025 tax sheet (rates, the One Big Beautiful Bill Act changes, depreciation limits and penalty amounts) built from IRS " +
                "Publication 17, Rev. Procs. 2024-40 and 2025-32, and Publication 946. AI answers can be wrong: when it matters, " +
                "check your course's explanation.",
            color = ink.mute,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(32.dp))
    }
}

/** Download, import or remove Gemma 4. Shown on the main screen until a model is installed. */
@Composable
fun ModelPanel(showChoice: Boolean = false) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { ModelSetup.importFile(context, uri) }
    }

    if (showChoice) {
        GemmaModel.entries.forEach { m ->
            Choice("Gemma 4 ${m.label}", Prefs.gemmaModel == m, m.note) { ModelSetup.switchModel(context, m) }
        }
        Toggle("Use the GPU", "Much faster on Snapdragon. Turn off only if Gemma crashes.", Prefs.gpu) { Prefs.updateGpu(it) }
        if (Prefs.gpu) {
            Toggle("Fast decoding", "Multi-token prediction: writes answers faster on the GPU, same answers.", Prefs.mtp) { Prefs.updateMtp(it) }
        }
        Toggle(
            "Keep Gemma loaded",
            "Holds it in memory while you study and for 20 minutes after you leave, so it doesn't reload every time. Shows a notification with a Stop button.",
            Prefs.keepWarm,
        ) {
            Prefs.updateKeepWarm(it)
            if (it) KeepWarm.shown(context) else KeepWarm.stop(context)
        }
        if (GemmaEngine.loads > 0) {
            Text(
                "Loaded ${GemmaEngine.loads} time${if (GemmaEngine.loads == 1) "" else "s"} since the app started; last load took " +
                    "${GemmaEngine.lastLoadMs / 1000} s on the ${GemmaEngine.backend}." +
                    if (!GemmaEngine.constrainedWorks) " One-letter lock unavailable on this phone: ${GemmaEngine.constrainedError}" else "",
                color = ink.mute,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    when (val st = ModelSetup.state) {
        is ModelSetup.State.Ready -> {
            Text(
                "Gemma 4 ${GemmaEngine.model.name} is on this phone" + if (GemmaEngine.loaded) " (running on the ${GemmaEngine.backend})." else ".",
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (showChoice) {
                OutlinedButton(onClick = { ModelSetup.delete(context) }, modifier = Modifier.padding(top = 8.dp)) { Text("Delete model file") }
            }
        }
        is ModelSetup.State.Working -> {
            Text(st.message, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            val p = st.progress
            if (p != null) {
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            if (Prefs.downloadId > 0) {
                OutlinedButton(onClick = { ModelSetup.cancel(context) }, modifier = Modifier.padding(top = 8.dp)) { Text("Cancel") }
            }
        }
        is ModelSetup.State.Missing -> {
            Text(st.message, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ModelSetup.download(context) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Download") }
                OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Choose file") }
            }
            Text(
                "Already have ${GemmaEngine.model.fileName} from Daily Facts or your browser? Choose file copies it in.",
                color = ink.mute,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GemmaEngine.model.page))) }
            }) { Text("Open the model page") }
        }
    }
}

@Composable
private fun GeminiPanel() {
    val ink = LocalInk.current
    val context = LocalContext.current
    var key by remember { mutableStateOf(Prefs.geminiKey) }
    var model by remember { mutableStateOf(Prefs.geminiModel) }
    var show by remember { mutableStateOf(false) }

    Text(
        "Optional. Gemini only sees a question when you tap Double-check (or below, when Gemma isn't sure). " +
            "On Google's free tier, people at Google may review what's sent, so use it for study material only.",
        color = ink.mute,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    OutlinedTextField(
        value = key,
        onValueChange = { key = it; Prefs.updateGeminiKey(it) },
        label = { Text("Gemini API key") },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { show = !show }) { Text(if (show) "Hide key" else "Show key") }
        TextButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }
        }) { Text("Get a free key") }
    }
    OutlinedTextField(
        value = model,
        onValueChange = { model = it; Prefs.updateGeminiModel(it) },
        label = { Text("Model") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Toggle("Double-check automatically when Gemma isn't sure", "Uses one free-tier request per low-confidence answer.", Prefs.autoCheck) {
        Prefs.updateAutoCheck(it)
    }
}

@Composable
private fun Heading(t: String) {
    Text(t, Modifier.padding(top = 26.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
}

@Composable
private fun Choice(label: String, selected: Boolean, note: String = "", onClick: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(label, fontSize = 16.sp)
            if (note.isNotEmpty()) Text(note, color = ink.mute, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Toggle(label: String, note: String, on: Boolean, set: (Boolean) -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { set(!on) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, fontSize = 16.sp)
            Text(note, color = ink.mute, fontSize = 13.sp)
        }
        Switch(checked = on, onCheckedChange = set)
    }
}
