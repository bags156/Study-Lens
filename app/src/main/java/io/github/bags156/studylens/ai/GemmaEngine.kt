package io.github.bags156.studylens.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** The two Gemma 4 sizes LiteRT-LM runs on phones. Both read images. */
enum class GemmaModel(val key: String, val label: String, val fileName: String, val page: String, val approxBytes: Long, val note: String) {
    E4B(
        "e4b", "E4B · 3.7 GB", "gemma-4-E4B-it.litertlm", "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm",
        3_650_000_000L, "The stronger reasoner. Recommended for tax and accounting questions.",
    ),
    E2B(
        "e2b", "E2B · 2.6 GB", "gemma-4-E2B-it.litertlm", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm",
        2_580_000_000L, "About twice as fast, noticeably less accurate.",
    ),
}

sealed class GemmaDownload {
    data class Running(val done: Long, val total: Long) : GemmaDownload()
    data object Finished : GemmaDownload()
    data class Failed(val reason: String) : GemmaDownload()
    data object None : GemmaDownload()
}

/**
 * Gemma 4 (Apache-2.0) run by LiteRT-LM inside the app. The model file is downloaded once from
 * Hugging Face, or imported from a file you already have (Daily Facts' copy works too).
 * Nothing it reads leaves the phone.
 */
object GemmaEngine {
    var model: GemmaModel = GemmaModel.E4B
    var useGpu = true
    var useMtp = true

    private var engine: Engine? = null
    private var backendName = ""
    private val lock = Mutex()

    val loaded: Boolean get() = engine != null
    val backend: String get() = backendName

    /** Written before risky native work and cleared after; if the app dies in between, the next start sees it. */
    const val GUARD = "gemmaCrashGuard"

    private fun mark(context: Context, what: String?) {
        val e = context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
        if (what == null) e.remove(GUARD) else e.putString(GUARD, what)
        e.commit()
    }

    fun modelFile(context: Context, m: GemmaModel = model): File = File(context.getExternalFilesDir(null) ?: context.filesDir, m.fileName)

    private fun partFile(context: Context): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "${model.fileName}.part")

    fun installed(context: Context, m: GemmaModel = model): Boolean = modelFile(context, m).let { it.exists() && it.length() > 500_000_000L }

    /**
     * Answers from the page text, or from the photo when [image] is given. The reply streams into [onText]
     * (the whole reply so far, from a background thread) as it is written. With [pattern], the output is
     * constrained to match that regular expression (LiteRT-LM constrained decoding); if this phone's runtime
     * can't do that, it answers unconstrained and the caller's checks apply. One request at a time.
     */
    suspend fun ask(
        context: Context,
        system: String,
        image: File?,
        user: String,
        maxTokens: Int = 600,
        pattern: String? = null,
        onText: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val e = engine ?: open(context).also { engine = it }
            if (pattern != null && constrainedWorks) {
                try {
                    return@withLock generate(e, system, image, user, maxTokens, pattern, onText)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    constrainedWorks = false
                    constrainedError = t.message ?: t.javaClass.simpleName
                }
            }
            generate(e, system, image, user, maxTokens, null, onText)
        }
    }

    /** False once constrained decoding has failed on this phone (then replies are checked after the fact). */
    @Volatile var constrainedWorks = true
        private set
    var constrainedError = ""
        private set

    private suspend fun generate(e: Engine, system: String, image: File?, user: String, maxTokens: Int, pattern: String?, onText: (String) -> Unit): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 16, topP = 0.95, temperature = 0.2),
            maxOutputToken = maxTokens,
            // Thinking would write a long hidden reasoning trace before the answer: far too slow here.
            thinkingConfig = ThinkingConfig(enableThinking = false),
            enableResponseFormat = pattern != null,
        )
        val message = if (image != null) {
            Contents.of(Content.ImageFile(image.absolutePath), Content.Text(user))
        } else {
            Contents.of(Content.Text(user))
        }
        return e.createConversation(config).use { c ->
            val sb = StringBuilder()
            c.sendMessageAsync(message, responseFormat = pattern?.let { ResponseFormat.regex(it) }).collect { m ->
                val t = m.toString()
                // Chunks are normally new text; if a runtime ever sends the whole reply so far, replace.
                if (sb.isNotEmpty() && t.length >= sb.length && t.startsWith(sb)) sb.setLength(0)
                sb.append(t)
                onText(sb.toString())
            }
            sb.toString()
        }
    }

    /** How long the last load took, and how many times Gemma has loaded since the app started. */
    var lastLoadMs = 0L
        private set
    var loads = 0
        private set

    /** Unloads Gemma unless it's answering right now (then it stays; the next idle moment can unload it). */
    fun closeIfIdle(): Boolean {
        if (!lock.tryLock()) return false
        try {
            close()
        } finally {
            lock.unlock()
        }
        return true
    }

    /** Loads Gemma ahead of the first question, so it doesn't add its load time to an answer. */
    suspend fun warm(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock { if (engine == null) engine = open(context) }
    }

    /**
     * Fastest setup that starts: GPU with multi-token prediction (speculative decoding, which Google
     * recommends for every GPU task), then plain GPU, then CPU.
     */
    private fun open(context: Context): Engine {
        val path = modelFile(context).absolutePath
        var last: Throwable? = null
        val tries = when {
            !useGpu -> listOf("CPU")
            useMtp -> listOf("GPU+MTP", "GPU", "CPU")
            else -> listOf("GPU", "CPU")
        }
        for (name in tries) {
            val gpu = name.startsWith("GPU")
            val e = Engine(
                EngineConfig(
                    modelPath = path,
                    backend = if (gpu) Backend.GPU() else Backend.CPU(),
                    visionBackend = if (gpu) Backend.GPU() else Backend.CPU(),
                    cacheDir = context.cacheDir.absolutePath,
                    speculativeDecodingConfig = SpeculativeDecodingConfig(
                        if (name == "GPU+MTP") SpeculativeDecodingMode.ADAPTIVE else SpeculativeDecodingMode.OFF,
                    ),
                ),
            )
            // Only a crash while loading on the GPU makes the next start use the CPU. A crash (or the app
            // being closed) while answering doesn't: that switch made everything far slower for no reason.
            if (gpu) mark(context, "load-$name")
            val t0 = System.currentTimeMillis()
            try {
                e.initialize()
                mark(context, null)
                backendName = name
                lastLoadMs = System.currentTimeMillis() - t0
                loads++
                return e
            } catch (t: Throwable) {
                mark(context, null)
                last = t
                runCatching { e.close() }
            }
        }
        throw IllegalStateException("Gemma couldn't start: ${last?.message}", last)
    }

    fun close() {
        runCatching { engine?.close() }
        engine = null
        backendName = ""
    }

    /* ---------- getting the model file ---------- */

    fun startDownload(context: Context): Long {
        partFile(context).delete()
        val dm = context.getSystemService(DownloadManager::class.java)
        val req = DownloadManager.Request(Uri.parse("${model.page}/resolve/main/${model.fileName}"))
            .setTitle("Gemma 4 ${model.name} for Study Lens")
            .setDescription("On-device AI model, ${model.label.substringAfter("· ")}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, null, "${model.fileName}.part")
            .setAllowedOverMetered(true)
        return dm.enqueue(req)
    }

    fun checkDownload(context: Context, id: Long): GemmaDownload {
        if (id <= 0) return GemmaDownload.None
        val dm = context.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return GemmaDownload.None
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val part = partFile(context)
                    if (part.exists()) {
                        modelFile(context).delete()
                        part.renameTo(modelFile(context))
                    }
                    if (installed(context)) GemmaDownload.Finished else GemmaDownload.Failed("The downloaded file is incomplete. Try again.")
                }
                DownloadManager.STATUS_FAILED -> GemmaDownload.Failed(
                    when (reason) {
                        401, 403 -> "Hugging Face asked for a sign-in. Download the file in your browser, then use Choose file."
                        404 -> "The model file has moved. Download it in your browser, then use Choose file."
                        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free storage (needs about ${model.label.substringAfter("· ")})."
                        else -> "The download failed (code $reason). Try again, or download in your browser and use Choose file."
                    },
                )
                else -> GemmaDownload.Running(done, if (total > 0) total else model.approxBytes)
            }
        }
    }

    fun cancelDownload(context: Context, id: Long) {
        if (id > 0) context.getSystemService(DownloadManager::class.java).remove(id)
        partFile(context).delete()
    }

    suspend fun importFrom(context: Context, uri: Uri, onProgress: (Long) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val part = partFile(context)
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(1 shl 20)
                    var copied = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                        if (copied % (64L shl 20) < n) onProgress(copied)
                    }
                }
            }
            true
        }.getOrDefault(false)
        if (ok && part.length() > 500_000_000L) {
            close()
            modelFile(context).delete()
            part.renameTo(modelFile(context))
        } else {
            part.delete()
            false
        }
    }

    fun delete(context: Context) {
        close()
        modelFile(context).delete()
        partFile(context).delete()
    }
}
