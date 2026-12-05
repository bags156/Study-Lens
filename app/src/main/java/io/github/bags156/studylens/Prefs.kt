package io.github.bags156.studylens

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.bags156.studylens.ai.Exam
import io.github.bags156.studylens.ai.Gemini
import io.github.bags156.studylens.ai.GemmaEngine
import io.github.bags156.studylens.ai.GemmaModel

/** Everything you can set, kept in private app storage and readable by the UI as Compose state. */
object Prefs {
    private lateinit var sp: SharedPreferences

    var exam by mutableStateOf(Exam.EA1)
        private set
    var autoSolve by mutableStateOf(true)
        private set
    var quiz by mutableStateOf(false)
        private set
    var geminiKey by mutableStateOf("")
        private set
    var geminiModel by mutableStateOf(Gemini.DEFAULT_MODEL)
        private set
    var autoCheck by mutableStateOf(false)
        private set
    var gemmaModel by mutableStateOf(GemmaModel.E4B)
        private set
    var gpu by mutableStateOf(true)
        private set
    var mtp by mutableStateOf(true)
        private set
    /** "gemma" (on this phone) or "gemini" (Google's API with your key). */
    var answerWith by mutableStateOf("gemma")
        private set
    /** Keep Gemma loaded for a while after you leave the app, so coming back doesn't reload it. */
    var keepWarm by mutableStateOf(true)
        private set

    val useGemini: Boolean get() = answerWith == "gemini" && geminiKey.isNotBlank()

    /** Shown once in Settings after the app recovered from a Gemma crash. */
    var notice by mutableStateOf("")

    fun init(context: Context) {
        sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        exam = Exam.of(sp.getString("exam", Exam.EA1.key))
        autoSolve = sp.getBoolean("autoSolve", true)
        quiz = sp.getBoolean("quiz", false)
        geminiKey = sp.getString("geminiKey", "").orEmpty()
        geminiModel = sp.getString("geminiModel", Gemini.DEFAULT_MODEL).orEmpty().ifBlank { Gemini.DEFAULT_MODEL }
        autoCheck = sp.getBoolean("autoCheck", false)
        gemmaModel = GemmaModel.entries.firstOrNull { it.key == sp.getString("gemmaModel", GemmaModel.E4B.key) } ?: GemmaModel.E4B
        gpu = sp.getBoolean("gpu", true)
        mtp = sp.getBoolean("mtp", true)
        answerWith = sp.getString("answerWith", "gemma").orEmpty()
        keepWarm = sp.getBoolean("keepWarm", true)

        // Up to 0.3.0, closing the app while Gemma was answering could switch it to the much slower CPU
        // for good. Undo that once.
        if (!sp.getBoolean("gpuReset040", false)) {
            gpu = true
            sp.edit().putBoolean("gpu", true).putBoolean("gpuReset040", true).apply()
        }

        // The app died while Gemma was loading last time: don't crash the same way again.
        when (sp.getString(GemmaEngine.GUARD, null)) {
            "load-GPU+MTP" -> {
                mtp = false
                sp.edit().putBoolean("mtp", false).apply()
                notice = "Gemma closed the app while starting fast decoding, so that's off now. It still runs on the GPU. You can turn it back on below."
            }
            "load-GPU" -> {
                gpu = false
                sp.edit().putBoolean("gpu", false).apply()
                notice = "Gemma closed the app while starting on the GPU, so it now uses the CPU (much slower). You can switch back below."
            }
        }
        sp.edit().remove(GemmaEngine.GUARD).commit()
        GemmaEngine.model = gemmaModel
        GemmaEngine.useGpu = gpu
        GemmaEngine.useMtp = mtp
    }

    fun updateExam(e: Exam) { exam = e; sp.edit().putString("exam", e.key).apply() }
    fun updateAutoSolve(on: Boolean) { autoSolve = on; sp.edit().putBoolean("autoSolve", on).apply() }
    fun updateQuiz(on: Boolean) { quiz = on; sp.edit().putBoolean("quiz", on).apply() }
    fun updateGeminiKey(k: String) { geminiKey = k.trim(); sp.edit().putString("geminiKey", geminiKey).apply() }
    fun updateGeminiModel(m: String) { geminiModel = m.trim(); sp.edit().putString("geminiModel", geminiModel).apply() }
    fun updateAutoCheck(on: Boolean) { autoCheck = on; sp.edit().putBoolean("autoCheck", on).apply() }

    fun updateGemmaModel(m: GemmaModel) {
        gemmaModel = m
        sp.edit().putString("gemmaModel", m.key).apply()
        GemmaEngine.close()
        GemmaEngine.model = m
    }

    fun updateAnswerWith(v: String) { answerWith = v; sp.edit().putString("answerWith", v).apply() }
    fun updateKeepWarm(on: Boolean) { keepWarm = on; sp.edit().putBoolean("keepWarm", on).apply() }

    fun updateMtp(on: Boolean) {
        mtp = on
        sp.edit().putBoolean("mtp", on).apply()
        GemmaEngine.close()
        GemmaEngine.useMtp = on
    }

    fun updateGpu(on: Boolean) {
        gpu = on
        sp.edit().putBoolean("gpu", on).apply()
        GemmaEngine.close()
        GemmaEngine.useGpu = on
    }

    var downloadId: Long
        get() = sp.getLong("gemmaDownload", 0)
        set(v) { sp.edit().putLong("gemmaDownload", v).apply() }
}
