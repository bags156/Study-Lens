package io.github.bags156.studylens

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.bags156.studylens.ai.GemmaDownload
import io.github.bags156.studylens.ai.GemmaEngine
import io.github.bags156.studylens.ai.GemmaModel

/** Whether Gemma 4 is on the phone, and getting it there. */
object ModelSetup {
    sealed class State {
        data class Missing(val message: String) : State()
        data class Working(val message: String, val progress: Float?) : State()
        data object Ready : State()
    }

    var state by mutableStateOf<State>(State.Missing(""))
        private set

    val ready: Boolean get() = state is State.Ready
    val downloading: Boolean get() = state is State.Working

    private fun missing(m: GemmaModel = GemmaEngine.model) =
        State.Missing("Gemma 4 ${m.name} needs a one-time download of about ${m.label.substringAfter("· ")}. It runs entirely on your phone after that.")

    fun refresh(context: Context) {
        val id = Prefs.downloadId
        state = when {
            GemmaEngine.installed(context) -> State.Ready
            id > 0 -> when (val d = GemmaEngine.checkDownload(context, id)) {
                is GemmaDownload.Running -> State.Working(
                    "Downloading Gemma 4 ${GemmaEngine.model.name}: ${d.done / 1_000_000} of ${d.total / 1_000_000} MB",
                    (d.done.toFloat() / d.total).coerceIn(0f, 1f),
                )
                GemmaDownload.Finished -> { Prefs.downloadId = 0; State.Ready }
                is GemmaDownload.Failed -> { Prefs.downloadId = 0; State.Missing(d.reason) }
                GemmaDownload.None -> { Prefs.downloadId = 0; missing() }
            }
            else -> missing()
        }
    }

    fun download(context: Context) {
        Prefs.downloadId = GemmaEngine.startDownload(context)
        state = State.Working("Starting the download…", 0f)
    }

    fun cancel(context: Context) {
        GemmaEngine.cancelDownload(context, Prefs.downloadId)
        Prefs.downloadId = 0
        state = missing()
    }

    fun delete(context: Context) {
        GemmaEngine.delete(context)
        state = missing()
    }

    fun switchModel(context: Context, m: GemmaModel) {
        if (downloading) cancel(context)
        Prefs.updateGemmaModel(m)
        refresh(context)
    }

    suspend fun importFile(context: Context, uri: Uri) {
        state = State.Working("Copying the model file…", null)
        val ok = GemmaEngine.importFrom(context, uri) { copied ->
            state = State.Working("Copying the model file: ${copied / 1_000_000} MB", null)
        }
        state = if (ok) State.Ready else State.Missing("That file couldn't be used. Pick the .litertlm file for Gemma 4 ${GemmaEngine.model.name}.")
    }
}
