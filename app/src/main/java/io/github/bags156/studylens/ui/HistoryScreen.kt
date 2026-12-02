package io.github.bags156.studylens.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bags156.studylens.Check
import io.github.bags156.studylens.History
import io.github.bags156.studylens.Nav
import io.github.bags156.studylens.Screen
import io.github.bags156.studylens.Solver
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen() {
    val ink = LocalInk.current
    val context = LocalContext.current
    val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { Nav.screen = Screen.Live }) { Text("‹ Back") }
            Box(Modifier.weight(1f))
            if (History.items.isNotEmpty()) TextButton(onClick = { History.clear(context) }) { Text("Clear all") }
        }
        Text("History", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 30.sp)
        Text("Questions you've answered on this phone, newest first. Only the text is kept.", color = ink.mute, fontSize = 14.sp)

        if (History.items.isEmpty()) {
            Text("Nothing yet.", color = ink.mute, modifier = Modifier.padding(top = 24.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            items(History.items, key = { it.id }) { s ->
                val a = s.local
                val check = s.check
                val verdict = when {
                    check is Check.Done && a.answer.isNotEmpty() && check.answer.answer == a.answer -> " · Gemini agrees"
                    check is Check.Done -> " · Gemini differs"
                    else -> ""
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            Solver.open(s)
                            Nav.screen = Screen.Live
                        }
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        a.question.ifBlank { a.raw.trim() },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = Serif,
                        fontSize = 16.sp,
                    )
                    Text(
                        listOf(a.answer.ifEmpty { a.headline }.take(24), s.exam.label, fmt.format(Date(s.time))).filter { it.isNotBlank() }.joinToString(" · ") + verdict,
                        color = if (verdict == " · Gemini differs") ink.red else ink.mute,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                HorizontalDivider(color = ink.rule)
            }
        }
    }
}
