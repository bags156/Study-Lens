package io.github.bags156.studylens.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bags156.studylens.Check
import io.github.bags156.studylens.Nav
import io.github.bags156.studylens.Prefs
import io.github.bags156.studylens.Screen
import io.github.bags156.studylens.Solved
import io.github.bags156.studylens.Solver
import io.github.bags156.studylens.ai.Answer

/** The graded card: the question as read, the choices with the right bubble filled, then why. */
@Composable
fun AnswerCard(s: Solved, quiz: Boolean) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val a = s.local
    val multiple = a.choices.isNotEmpty() && a.answer.isNotEmpty()
    val hidden = quiz && multiple && s.picked == null

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(s.exam.label, color = ink.mute, fontSize = 13.sp)
            if (a.confidence.isNotEmpty()) {
                Text(
                    "Confidence: ${a.confidence}",
                    color = if (a.isLow) ink.red else ink.mute,
                    fontSize = 13.sp,
                    fontWeight = if (a.isLow) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }

        if (a.question.isBlank() && a.answer.isEmpty() && a.answerText.isBlank()) {
            // The model didn't follow the format: show what it said.
            Text(a.raw.trim(), Modifier.padding(top = 10.dp), fontSize = 16.sp, lineHeight = 23.sp)
            return@Column
        }

        if (a.question.isNotBlank()) {
            Text(a.question, Modifier.padding(top = 8.dp, bottom = 12.dp), fontFamily = Serif, fontSize = 18.sp, lineHeight = 26.sp)
        } else {
            Spacer(Modifier.height(10.dp))
        }

        if (s.matched == false) {
            Text(
                "Working it out without the choices, Gemma got ${s.blind}, which isn't one of them. " +
                    "It then picked ${a.answer.ifEmpty { "an answer" }} by looking at the choices, so treat this one as unsure: " +
                    "the math or a fact was probably misread.",
                Modifier.fillMaxWidth().padding(bottom = 12.dp).border(1.5.dp, ink.red, RoundedCornerShape(12.dp)).padding(12.dp),
                color = ink.red,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }

        if (s.unsettled) {
            Text(
                "Gemma couldn't settle on one answer, even when asked twice. Treat this one as unanswered: double-check it or use your course's explanation.",
                Modifier.fillMaxWidth().padding(bottom = 12.dp).border(1.5.dp, ink.red, RoundedCornerShape(12.dp)).padding(12.dp),
                color = ink.red,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }

        if (s.missing.isNotEmpty()) {
            val list = s.missing.joinToString(" and ")
            val one = s.missing.size == 1
            val pickedMissing = a.answer in s.missing
            Text(
                (if (pickedMissing) "Don't trust this answer. " else "") +
                    "Choice $list ${if (one) "isn't" else "aren't"} on the page, so Gemma may have made ${if (one) "it" else "them"} up. " +
                    "Get every choice in view (scroll down or zoom out on the screen) and try again.",
                Modifier.fillMaxWidth().padding(bottom = 12.dp).border(1.5.dp, ink.red, RoundedCornerShape(12.dp)).padding(12.dp),
                color = ink.red,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }

        a.choices.forEach { c ->
            val right = !hidden && c.label == a.answer
            val wrong = !hidden && s.picked == c.label && c.label != a.answer
            ChoiceRow(c.label, c.text, right, wrong, enabled = hidden, unseen = c.label in s.missing) { Solver.pick(context, c.label) }
            Spacer(Modifier.height(8.dp))
        }

        if (hidden) {
            Text("Pick your answer to see if you got it.", color = ink.mute, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            return@Column
        }

        s.picked?.let { p ->
            val correct = p == a.answer
            Text(
                if (correct) "You picked $p. Correct." else "You picked $p. The answer is ${a.answer}.",
                color = if (correct) ink.ok else ink.red,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Grade(a)
        if (s.matched == true) {
            Text(
                "Worked out without seeing the choices: ${s.blind}, which matches ${a.answer}.",
                color = ink.ok,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (a.why.isNotBlank()) Section("Why", a.why)
        if (a.work.isNotBlank()) Section(if (a.explained) "Work it out" else "Key step", a.work)
        if (a.wrong.isNotEmpty()) {
            Heading("Why not the others")
            a.wrong.forEach { w ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(w.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                    Text(w.why, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
        }
        if (a.rule.isNotBlank()) {
            Text(
                a.rule,
                Modifier.padding(top = 14.dp).border(1.5.dp, ink.ink, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (a.takeaway.isNotBlank()) {
            Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(ink.red))
                Text(a.takeaway, Modifier.padding(start = 12.dp), fontFamily = Serif, fontSize = 17.sp, lineHeight = 24.sp)
            }
        }

        if (s.partial) {
            Text("Writing…", color = ink.mute, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
        } else {
            Explain(s)
            if (s.by != "gemini") DoubleCheck(s)
        }
        if (s.timing.isNotBlank()) {
            Text(s.timing, color = ink.mute, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 14.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The full breakdown, written by Gemma only when asked for (it takes several times longer than the answer). */
@Composable
private fun Explain(s: Solved) {
    val ink = LocalInk.current
    val context = LocalContext.current
    when {
        s.explaining -> Text("Explaining every choice…", color = ink.mute, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
        s.local.explained -> Unit
        s.local.choices.isEmpty() && s.local.answer.isEmpty() -> Unit
        else -> {
            if (s.explainError.isNotBlank()) Text(s.explainError, color = ink.red, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
            OutlinedButton(
                onClick = { Solver.explain(context) },
                modifier = Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Explain every choice") }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, text: String, right: Boolean, wrong: Boolean, enabled: Boolean, unseen: Boolean, onPick: () -> Unit) {
    val ink = LocalInk.current
    val border = when {
        right -> ink.ink
        wrong -> ink.red
        else -> ink.rule
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .border(1.5.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .then(if (right) Modifier.background(ink.ink, CircleShape) else Modifier)
                .border(2.dp, if (wrong) ink.red else ink.ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = when {
                    right -> ink.bg
                    wrong -> ink.red
                    else -> ink.ink
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                textDecoration = if (wrong) TextDecoration.LineThrough else null,
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(text, fontSize = 16.sp, lineHeight = 22.sp, color = if (unseen) ink.mute else ink.ink)
            if (unseen) Text("Not on the page", color = ink.red, fontSize = 12.sp)
        }
        if (right) {
            Text("✓", color = ink.red, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp).rotate(-8f))
        }
    }
}

@Composable
private fun Grade(a: Answer) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).background(ink.card, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            a.answer.ifEmpty { "✓" },
            color = ink.red,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic,
            modifier = Modifier.rotate(-6f).padding(end = 16.dp),
        )
        Text(a.headline.ifBlank { "See below" }, fontFamily = Serif, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Heading(t: String) {
    Text(t, Modifier.padding(top = 18.dp, bottom = 4.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
}

@Composable
private fun Section(title: String, body: String) {
    Heading(title)
    Text(body, fontSize = 16.sp, lineHeight = 23.sp)
}

@Composable
private fun DoubleCheck(s: Solved) {
    val ink = LocalInk.current
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 20.dp).background(ink.card, RoundedCornerShape(14.dp)).padding(14.dp)) {
        when (val c = s.check) {
            Check.None -> {
                if (Prefs.geminiKey.isBlank()) {
                    Text("Want a second opinion? Add a free Gemini key in Settings to double-check answers.", color = ink.mute, fontSize = 15.sp)
                    OutlinedButton(onClick = { Nav.screen = Screen.Settings }, modifier = Modifier.padding(top = 8.dp)) { Text("Open Settings") }
                } else {
                    Text(
                        if (s.local.isLow) "Gemma isn't sure about this one." else "Not sure? Ask Gemini for a second opinion.",
                        color = if (s.local.isLow) ink.red else ink.mute,
                        fontSize = 15.sp,
                    )
                    Button(onClick = { Solver.doubleCheck(context) }, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Double-check with Gemini")
                    }
                    if (!s.hasPhoto) Text("Sends the question text (the photo isn't kept for saved questions).", color = ink.mute, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Check.Running -> Text("Asking Gemini…", color = ink.mute, fontSize = 15.sp)
            is Check.Failed -> {
                Text(c.message, color = ink.red, fontSize = 15.sp)
                OutlinedButton(onClick = { Solver.doubleCheck(context) }, modifier = Modifier.padding(top = 8.dp)) { Text("Try again") }
            }
            is Check.Done -> GeminiVerdict(s.local, c.answer, c.model)
        }
    }
}

@Composable
private fun GeminiVerdict(local: Answer, g: Answer, model: String) {
    val ink = LocalInk.current
    val sameLetter = local.answer.isNotEmpty() && local.answer == g.answer
    val sameText = local.answer.isEmpty() && g.answer.isEmpty() && local.answerText.isNotBlank() &&
        local.answerText.filter { it.isLetterOrDigit() }.equals(g.answerText.filter { it.isLetterOrDigit() }, ignoreCase = true)
    val agrees = sameLetter || sameText
    val pick = g.answer.ifEmpty { g.headline }
    Text(
        when {
            agrees -> "Gemini agrees: ${g.answer.ifEmpty { g.headline }}"
            pick.isBlank() -> "Gemini's answer"
            else -> "Gemini says $pick"
        },
        color = if (agrees) ink.ok else ink.red,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
    )
    if (!agrees) {
        if (g.answer.isNotEmpty() && g.headline.isNotBlank()) Text(g.headline, fontFamily = Serif, fontSize = 17.sp, modifier = Modifier.padding(top = 6.dp))
        val why = g.why.ifBlank { if (g.question.isBlank()) g.raw.trim() else "" }
        if (why.isNotBlank()) Text(why, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp))
        if (g.rule.isNotBlank()) Text(g.rule, color = ink.mute, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Text(
            "When they disagree, check your course's explanation before trusting either.",
            color = ink.mute, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
        )
    }
    Text(model, color = ink.mute, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
}
