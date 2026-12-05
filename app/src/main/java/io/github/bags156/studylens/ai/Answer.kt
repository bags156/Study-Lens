package io.github.bags156.studylens.ai

data class Choice(val label: String, val text: String)

data class Wrong(val label: String, val why: String)

/** One worked question, parsed from the model's tagged reply. */
data class Answer(
    val question: String = "",
    val choices: List<Choice> = emptyList(),
    val work: String = "",
    /** The letter of the right choice, or empty when the question isn't multiple choice. */
    val answer: String = "",
    val answerText: String = "",
    /** "high", "medium", "low" or "". */
    val confidence: String = "",
    val why: String = "",
    val wrong: List<Wrong> = emptyList(),
    val rule: String = "",
    val takeaway: String = "",
    /** Set when the model couldn't read a question: what to change. */
    val none: String = "",
    val raw: String = "",
    /** The ANSWER line named more than one choice ("A, B and C", "all of them"): not a usable answer. */
    val ambiguous: Boolean = false,
    /** The figure worked out with the choices hidden (RESULT line), when the question was solved that way. */
    val result: String = "",
) {
    val readable: Boolean get() = none.isEmpty() && question.isNotBlank()
    val isLow: Boolean get() = confidence == "low"
    val headline: String get() = answerText.ifBlank { choices.firstOrNull { it.label == answer }?.text.orEmpty() }

    /** Adds the on-demand breakdown (working, why each other choice is wrong, takeaway) to a quick answer. */
    fun withExplanation(e: Answer): Answer = copy(
        work = e.work.ifBlank { work },
        wrong = e.wrong.filter { it.label != answer }.ifEmpty { wrong },
        takeaway = e.takeaway.ifBlank { takeaway },
    )

    /** The full breakdown is there (the quick answer has at most a one-line WORK). */
    val explained: Boolean get() = wrong.isNotEmpty()

    companion object {
        private val tag = Regex("""^(QUESTION|WORK|ANSWER_TEXT|ANSWER|RESULT|CONFIDENCE|WHY|NOT_([A-F])|RULE|TAKEAWAY|NONE)\s*[:\-]\s*(.*)$""", RegexOption.IGNORE_CASE)
        private val choice = Regex("""^\(?([A-F])[).:]\s+(.+)$""")

        /**
         * Reads the tagged format the prompts ask for. Small on-device models drift (markdown bold, bullets,
         * choices written inside QUESTION), so every rule here is forgiving.
         */
        fun parse(reply: String): Answer {
            val fields = linkedMapOf<String, StringBuilder>()
            val choices = mutableListOf<Choice>()
            val wrong = linkedMapOf<String, StringBuilder>()
            var current: StringBuilder? = null
            var inQuestion = false

            for (rawLine in reply.lines()) {
                val line = clean(rawLine)
                if (line.isEmpty()) continue
                val t = tag.find(line)
                if (t != null) {
                    val key = t.groupValues[1].uppercase()
                    val value = t.groupValues[3].trim()
                    inQuestion = key == "QUESTION"
                    current = if (key.startsWith("NOT_")) {
                        wrong.getOrPut(t.groupValues[2].uppercase()) { StringBuilder() }
                    } else {
                        fields.getOrPut(key) { StringBuilder() }
                    }
                    if (value.isNotEmpty()) current.appendLine(value)
                    continue
                }
                val c = choice.find(line)
                // Choice lines only count right after QUESTION (in either the full or the quick format).
                if (c != null && inQuestion) {
                    val label = c.groupValues[1].uppercase()
                    if (choices.none { it.label == label }) choices += Choice(label, c.groupValues[2].trim())
                    current = null
                    continue
                }
                current?.appendLine(line)
            }

            fun f(k: String) = fields[k]?.toString()?.trim().orEmpty()
            val labels = choices.map { it.label }.toSet()
            val answerField = f("ANSWER")
            val letter = Regex("""^\(?([A-F])\b""").find(answerField.uppercase())?.groupValues?.get(1)
            val answer = if (letter != null && (labels.isEmpty() || letter in labels)) letter else ""
            val named = Regex("""\b([A-F])\b""").findAll(answerField.uppercase()).map { it.groupValues[1] }.toSet()
            val ambiguous = named.size > 1 ||
                Regex("""\b(all|both|none|each|every)\b""", RegexOption.IGNORE_CASE).containsMatchIn(answerField) && named.size != 1
            val answerText = f("ANSWER_TEXT").ifBlank { if (answer.isEmpty()) answerField else "" }
            val conf = f("CONFIDENCE").lowercase().let { c ->
                when {
                    c.startsWith("high") -> "high"
                    c.startsWith("med") -> "medium"
                    c.startsWith("low") -> "low"
                    else -> ""
                }
            }
            return Answer(
                question = f("QUESTION"),
                choices = choices,
                work = f("WORK"),
                answer = answer,
                answerText = answerText,
                confidence = conf,
                why = f("WHY"),
                wrong = wrong.map { (k, v) -> Wrong(k, v.toString().trim()) }.filter { it.why.isNotEmpty() && it.label != answer },
                rule = f("RULE").takeUnless { it.equals("none", true) || it == "-" }.orEmpty(),
                takeaway = f("TAKEAWAY"),
                none = f("NONE"),
                raw = reply,
                ambiguous = ambiguous,
                result = f("RESULT").takeUnless { it.equals("none", true) }.orEmpty(),
            )
        }

        /** Strips markdown the model adds anyway: **bold**, leading bullets, headings. */
        private fun clean(s: String): String =
            s.trim()
                .replace("**", "")
                .replace("__", "")
                .removePrefix("#").removePrefix("#").removePrefix("#")
                .trim()
                .removePrefix("- ").removePrefix("* ")
                .trim()

        /** Word-overlap similarity, to tell whether two readings are the same question. */
        fun sameQuestion(a: String, b: String): Boolean {
            fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9$%]+")).filter { it.length > 2 }.toSet()
            val x = words(a)
            val y = words(b)
            if (x.isEmpty() || y.isEmpty()) return false
            val overlap = x.intersect(y).size.toDouble() / x.union(y).size
            return overlap >= 0.7
        }
    }
}
