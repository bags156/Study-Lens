package io.github.bags156.studylens.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Double-check: one request to Google's Gemini API with your own key. Only runs when you ask
 * (or when you turn on automatic double-checks for low-confidence answers). On the free tier Google
 * may have people review what's sent, so it's meant for study questions, not client documents.
 */
object Gemini {
    class Failure(message: String) : Exception(message)

    suspend fun ask(key: String, model: String, system: String, image: File?, user: String): String = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw Failure("Add your Gemini API key in Settings to double-check.")
        val parts = JSONArray()
        if (image != null && image.exists()) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(image.readBytes(), Base64.NO_WRAP)),
                ),
            )
        }
        parts.put(JSONObject().put("text", user))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.2).put("maxOutputTokens", 8192))

        val name = model.trim().ifEmpty { DEFAULT_MODEL }.removePrefix("models/")
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$name:generateContent").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key.trim())
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw Failure(explain(code, text, name))
            val json = JSONObject(text)
            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val block = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                throw Failure(if (block.isNotEmpty()) "Gemini declined to answer ($block)." else "Gemini sent back no answer. Try again.")
            }
            val out = StringBuilder()
            val p = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until p.length()) {
                val part = p.getJSONObject(i)
                if (part.optBoolean("thought", false)) continue
                out.append(part.optString("text"))
            }
            out.toString().ifBlank { throw Failure("Gemini sent back an empty answer. Try again.") }
        } finally {
            conn.disconnect()
        }
    }

    private fun explain(code: Int, body: String, model: String): String {
        val msg = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("")
        return when (code) {
            400 -> if (msg.contains("API key", true)) "Gemini didn't accept the key. Check it in Settings." else "Gemini couldn't read the request: $msg"
            401, 403 -> "Gemini refused the key (it may be restricted or turned off). $msg".trim()
            404 -> "Gemini has no model named \"$model\". Try gemini-flash-latest or gemini-2.5-flash in Settings."
            429 -> "You've hit the free tier's limit for now. It resets at midnight Pacific time, or try another model in Settings."
            in 500..599 -> "Gemini is having trouble right now ($code). Try again in a minute."
            else -> "Gemini error $code. $msg".trim()
        }
    }

    const val DEFAULT_MODEL = "gemini-flash-latest"
}
