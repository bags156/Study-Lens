package io.github.bags156.studylens

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import io.github.bags156.studylens.ai.Answer
import io.github.bags156.studylens.ai.Choice
import io.github.bags156.studylens.ai.Exam
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The last 200 questions, newest first, in a private file. Only text is kept (the model replies),
 * never the photos.
 */
object History {
    val items = mutableStateListOf<Solved>()
    private const val MAX = 200

    private fun file(context: Context) = File(context.filesDir, "history.json")

    fun load(context: Context) {
        items.clear()
        val f = file(context)
        if (!f.exists()) return
        runCatching {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val checkRaw = o.optString("checkRaw")
                val explainRaw = o.optString("explainRaw")
                var local = Answer.parse(o.optString("localRaw"))
                o.optJSONArray("choices")?.let { arr ->
                    val cs = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { Choice(it.getString("l"), it.getString("t")) } }
                    if (cs.isNotEmpty()) local = local.copy(choices = cs)
                }
                if (explainRaw.isNotBlank()) local = local.withExplanation(Answer.parse(explainRaw))
                items += Solved(
                    id = o.getLong("id"),
                    time = o.getLong("time"),
                    exam = Exam.of(o.optString("exam")),
                    local = local,
                    explainRaw = explainRaw,
                    check = if (checkRaw.isNotEmpty()) Check.Done(Answer.parse(checkRaw), o.optString("checkModel")) else Check.None,
                    picked = o.optString("picked").ifEmpty { null },
                    missing = o.optString("missing").split(",").filter { it.isNotBlank() },
                    blind = o.optString("blind"),
                    matched = if (o.has("matched")) o.getBoolean("matched") else null,
                    page = o.optString("page"),
                )
            }
        }
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        for (s in items) {
            val o = JSONObject()
                .put("id", s.id)
                .put("time", s.time)
                .put("exam", s.exam.key)
                .put("localRaw", s.local.raw)
                .put("picked", s.picked ?: "")
                .put("missing", s.missing.joinToString(","))
                .put("explainRaw", s.explainRaw)
                .put("blind", s.blind)
                .also { o -> s.matched?.let { o.put("matched", it) } }
                .put("choices", JSONArray().also { arr -> s.local.choices.forEach { arr.put(JSONObject().put("l", it.label).put("t", it.text)) } })
                .put("page", s.page)
            val c = s.check
            if (c is Check.Done) o.put("checkRaw", c.answer.raw).put("checkModel", c.model)
            arr.put(o)
        }
        runCatching {
            val tmp = File(context.filesDir, "history.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file(context))
        }
    }

    fun add(context: Context, s: Solved) {
        items.add(0, s)
        while (items.size > MAX) items.removeAt(items.lastIndex)
        save(context)
    }

    fun update(context: Context, id: Long, change: (Solved) -> Solved) {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return
        items[i] = change(items[i])
        save(context)
    }

    fun clear(context: Context) {
        items.clear()
        file(context).delete()
    }
}
