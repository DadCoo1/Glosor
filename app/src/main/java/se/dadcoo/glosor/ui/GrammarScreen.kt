package se.dadcoo.glosor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.GQuestion
import se.dadcoo.glosor.data.GTopic
import se.dadcoo.glosor.data.Grammar
import se.dadcoo.glosor.data.GrammarScore
import se.dadcoo.glosor.data.Repository

/** Enkel markering i texterna: **fet**, *kursiv*. */
fun rich(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("**", i) -> {
                val end = s.indexOf("**", i + 2)
                if (end < 0) { append(s.substring(i)); i = s.length }
                else { withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Palette.Deep)) { append(rich(s.substring(i + 2, end))) }; i = end + 2 }
            }
            s[i] == '*' -> {
                val end = s.indexOf('*', i + 1)
                if (end < 0) { append(s.substring(i)); i = s.length }
                else { withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(rich(s.substring(i + 1, end))) }; i = end + 1 }
            }
            else -> {
                val next = listOf(s.indexOf('*', i)).filter { it >= 0 }.minOrNull() ?: s.length
                append(s.substring(i, next)); i = next
            }
        }
    }
}

/** Grammatikens startsida: välj språk och ämne. */
@Composable
fun GrammarScreen(speaker: Speaker, startLang: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val data by repo.state.collectAsState()
    var tab by remember { mutableIntStateOf(Grammar.LANGS.indexOfFirst { it.first == startLang }.coerceAtLeast(0)) }
    var openTopic by remember { mutableStateOf<String?>(null) }
    val lang = Grammar.LANGS[tab].first
    val book = remember(lang) { try { Grammar.book(ctx, lang) } catch (e: Exception) { null } }

    val topic = openTopic?.let { id -> book?.topics?.firstOrNull { it.id == id } }
    if (topic != null) {
        androidx.activity.compose.BackHandler { openTopic = null }
        TopicScreen(topic, lang, speaker, data.grammarScores[topic.id], onBack = { openTopic = null }) { pct ->
            repo.saveGrammarScore(topic.id, pct)
        }
        return
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text("Grammatik", fontFamily = Hand, fontSize = 32.sp, color = Palette.Deep)
        }
        TabRow(selectedTabIndex = tab, containerColor = Palette.Desk, contentColor = Palette.Ocean,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), color = Palette.Ocean) }) {
            Grammar.LANGS.forEachIndexed { i, (_, name) -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name) }) }
        }
        if (book == null) { Text("Kunde inte läsa grammatiken.", Modifier.padding(16.dp)); return@Column }
        val scores = data.grammarScores
        val tested = book.topics.count { scores[it.id]?.attempts ?: 0 > 0 }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("${book.topics.size} ämnen · testade: $tested · tryck på ett ämne för förklaringar, exempel, minnesramsor och självtest.",
                    fontSize = 13.sp, color = Palette.Pencil)
            }
            items(book.topics, key = { it.id }) { t ->
                val s = scores[t.id]
                val review = Grammar.needsReview(s)
                PaperCard(Modifier.fillMaxWidth().clickable { openTopic = t.id }, seed = t.id.hashCode(), elevation = 3.dp, ruled = false,
                    paper = when { s == null || s.attempts == 0 -> Palette.Paper; review -> Palette.OsakerPaper; s.best >= 80 -> Palette.KanPaper; else -> Palette.KanIntePaper }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.icon, fontSize = 28.sp, modifier = Modifier.width(44.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontFamily = Hand, fontSize = 24.sp, color = Palette.Ink)
                            Text(
                                when {
                                    s == null || s.attempts == 0 -> "${t.mnemonics.size} minnesramsor · ${t.quiz.size} frågor"
                                    review -> "Dags att repetera · senast ${s.last} %"
                                    else -> "Bästa resultat ${s.best} %"
                                }, fontSize = 13.sp, color = if (review) Palette.Osaker else Palette.Pencil)
                        }
                        if (s != null && s.attempts > 0) Text(if (s.best >= 80 && !review) "⭐" else "↻", fontSize = 20.sp)
                    }
                }
            }
            item { Spacer(Modifier.height(30.dp)) }
        }
    }
}

/** Ett ämne: förklaring, exempel, tabeller, minnesramsor och självtest. */
@Composable
private fun TopicScreen(t: GTopic, lang: String, speaker: Speaker, score: GrammarScore?, onBack: () -> Unit, onScore: (Int) -> Unit) {
    var quiz by remember(t.id) { mutableStateOf(false) }
    if (quiz) {
        androidx.activity.compose.BackHandler { quiz = false }
        QuizScreen(t, onClose = { quiz = false }, onScore = onScore)
        return
    }
    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text(t.icon + " " + t.title, fontFamily = Hand, fontSize = 26.sp, color = Palette.Deep, modifier = Modifier.weight(1f))
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(rich(t.intro), fontSize = 16.sp, color = Palette.Ink, lineHeight = 23.sp, modifier = Modifier.padding(vertical = 8.dp))

            t.sections.forEach { s ->
                PaperCard(Modifier.fillMaxWidth().padding(vertical = 6.dp), seed = s.h.hashCode(), elevation = 3.dp, ruled = false) {
                    Column(Modifier.padding(16.dp)) {
                        if (s.h.isNotBlank()) Text(s.h, fontFamily = Hand, fontSize = 24.sp, color = Palette.Ocean)
                        if (s.text.isNotBlank()) Text(rich(s.text), fontSize = 15.sp, color = Palette.Ink, lineHeight = 22.sp,
                            modifier = Modifier.padding(top = 4.dp))
                        if (s.table.isNotEmpty()) GrammarTable(s.table)
                        s.examples.forEach { e ->
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = lang != "swe") { speaker.speak(e.t, lang) }.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(e.t, fontFamily = Hand, fontSize = 21.sp, color = Palette.Deep)
                                    if (e.sv.isNotBlank()) Text(e.sv, fontSize = 14.sp, color = Palette.Pencil)
                                }
                                if (lang != "swe") Text("🔊", fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }

            if (t.mnemonics.isNotEmpty()) {
                Text("MINNESRAMSOR", fontSize = 11.sp, letterSpacing = 1.5.sp, color = Palette.Pencil, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                t.mnemonics.forEachIndexed { i, m ->
                    // Ramsorna ser ut som gula lappar
                    PaperCard(Modifier.fillMaxWidth().padding(vertical = 6.dp).rotate(if (i % 2 == 0) -0.8f else 0.8f),
                        seed = m.title.hashCode(), elevation = 5.dp, ruled = false, paper = Color(0xFFFFF4B8)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("💡 " + m.title, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink)
                            Text(rich(m.text), fontSize = 16.sp, color = Palette.Ink, lineHeight = 23.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            if (score != null && score.attempts > 0) Text("Senast: ${score.last} %  ·  Bästa: ${score.best} %", color = Palette.Pencil,
                modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(8.dp))
            BigButton("Testa dig själv (${t.quiz.size} frågor)") { quiz = true }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/**
 * Tabell med raka kolumner: varje kolumn får samma bredd i alla rader (bredaste cellen, högst 230 dp),
 * alla celler i en rad får samma höjd och tabellen anpassas till skärmbredden (texten radbryts).
 * Bara om kolumnerna inte ens får plats med minsta bredd kan tabellen scrollas i sidled.
 */
@Composable
private fun GrammarTable(rows: List<List<String>>) {
    val cols = rows.maxOfOrNull { it.size } ?: return
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val available = constraints.maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState())
            .border(1.dp, Palette.Rule, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))) {
            androidx.compose.ui.layout.Layout(content = {
                rows.forEachIndexed { r, row ->
                    for (c in 0 until cols) {
                        val bg = if (r == 0) Palette.DeskDark else if (r % 2 == 0) Palette.Foam else Palette.Paper
                        Box(Modifier.background(bg)) {
                            Text(rich(row.getOrElse(c) { "" }), Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                fontSize = 14.sp, lineHeight = 19.sp, color = Palette.Ink,
                                fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }) { measurables, _ ->
                val minW = 56.dp.roundToPx(); val maxW = 230.dp.roundToPx()
                val widths = IntArray(cols)
                measurables.forEachIndexed { i, m ->
                    val c = i % cols
                    widths[c] = maxOf(widths[c], m.maxIntrinsicWidth(Int.MAX_VALUE).coerceIn(minW, maxW))
                }
                // För bred? Krymp kolumnerna så att hela tabellen syns. Ingen kolumn blir smalare än sitt
                // längsta ord (inga ord delas mitt itu) – det som krymps är kolumner med text som kan radbrytas.
                val mins = IntArray(cols)
                measurables.forEachIndexed { i, m ->
                    val c = i % cols
                    mins[c] = maxOf(mins[c], m.minIntrinsicWidth(Int.MAX_VALUE).coerceAtMost(widths[c]))
                }
                val excess = widths.sum() - available
                if (excess > 0) {
                    val slack = IntArray(cols) { widths[it] - mins[it] }
                    val slackTotal = slack.sum()
                    if (slackTotal > 0) {
                        val cut = minOf(excess, slackTotal)
                        var given = 0
                        val order = (0 until cols).sortedByDescending { slack[it] }
                        for ((k, c) in order.withIndex()) {
                            val d = if (k == order.lastIndex) cut - given else (cut.toLong() * slack[c] / slackTotal).toInt()
                            val dd = minOf(d, slack[c])
                            widths[c] -= dd; given += dd
                        }
                    }
                }
                // Fyll ut till hela bredden om tabellen är smalare än skärmen
                val total = widths.sum()
                if (total in 1 until available) {
                    val extra = available - total
                    var given = 0
                    for (c in 0 until cols) {
                        val add = if (c == cols - 1) extra - given else extra * widths[c] / total
                        widths[c] += add; given += add
                    }
                }
                val rowCount = (measurables.size + cols - 1) / cols
                val heights = IntArray(rowCount)
                measurables.forEachIndexed { i, m ->
                    val r = i / cols
                    heights[r] = maxOf(heights[r], m.minIntrinsicHeight(widths[i % cols]))
                }
                val placeables = measurables.mapIndexed { i, m ->
                    m.measure(androidx.compose.ui.unit.Constraints.fixed(widths[i % cols], heights[i / cols]))
                }
                val tableW = widths.sum(); val tableH = heights.sum()
                layout(tableW, tableH) {
                    var y = 0
                    for (r in 0 until rowCount) {
                        var x = 0
                        for (c in 0 until cols) {
                            placeables[r * cols + c].placeRelative(x, y)
                            x += widths[c]
                        }
                        y += heights[r]
                    }
                }
            }
        }
    }
}

/** Självtest: en fråga i taget, svarsalternativen blandas, förklaring direkt efter svaret. */
@Composable
private fun QuizScreen(t: GTopic, onClose: () -> Unit, onScore: (Int) -> Unit) {
    data class Shuffled(val q: GQuestion, val options: List<Pair<String, Boolean>>)
    var round by remember { mutableIntStateOf(0) }
    val questions = remember(t.id, round) {
        t.quiz.shuffled().map { q -> Shuffled(q, q.o.mapIndexed { i, o -> o to (i == q.a) }.shuffled()) }
    }
    var index by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var correct by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text("Testa dig: " + t.title, fontWeight = FontWeight.SemiBold, color = Palette.Ink, modifier = Modifier.weight(1f))
            if (!done) Text("${index + 1} / ${questions.size}", color = Palette.Pencil, modifier = Modifier.padding(end = 12.dp))
        }
        LinearProgressIndicator(progress = { if (done) 1f else index.toFloat() / questions.size },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = Palette.Ocean, trackColor = Palette.DeskDark)

        if (done) {
            val pct = if (questions.isEmpty()) 0 else correct * 100 / questions.size
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                PaperCard(Modifier.fillMaxWidth().height(220.dp).rotate(-1f), seed = 77, paper = if (pct >= 80) Palette.KanPaper else Palette.OsakerPaper) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$correct / ${questions.size}", fontFamily = Hand, fontSize = 56.sp, color = Palette.Ocean)
                        Text(when {
                            pct == 100 -> "Alla rätt! ⭐⭐⭐"
                            pct >= 80 -> "Mycket bra! ⭐⭐"
                            pct >= 50 -> "Bra – läs ramsorna igen och testa en gång till."
                            else -> "Läs igenom ämnet och prova igen."
                        }, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink, textAlign = TextAlign.Center)
                    }
                }
                Spacer(Modifier.height(20.dp))
                BigButton("Klar") { onClose() }
                TextButton(onClick = { round++; index = 0; chosen = null; correct = 0; done = false }) { Text("Gör testet igen") }
            }
            return@Column
        }

        AnimatedContent(targetState = index, label = "quiz",
            transitionSpec = { slideInHorizontally(tween(280)) { it / 3 } + fadeIn(tween(280)) togetherWith fadeOut(tween(100)) }) { i ->
            val sq = questions.getOrNull(i) ?: return@AnimatedContent
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                PaperCard(Modifier.fillMaxWidth().padding(vertical = 8.dp), seed = sq.q.q.hashCode()) {
                    Text(rich(sq.q.q), Modifier.padding(horizontal = 18.dp, vertical = 28.dp), fontFamily = Hand, fontSize = 26.sp,
                        color = Palette.Ink, lineHeight = 30.sp)
                }
                sq.options.forEachIndexed { oi, (text, right) ->
                    val c = chosen
                    val bg = when {
                        c == null -> Palette.Paper
                        right -> Palette.KanPaper
                        c == oi -> Palette.KanIntePaper
                        else -> Palette.Paper
                    }
                    val fg = when {
                        c != null && right -> Palette.Kan
                        c == oi && !right -> Palette.KanInte
                        else -> Palette.Ink
                    }
                    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(bg)
                        .border(1.dp, if (c != null && (right || c == oi)) fg else Palette.Rule, RoundedCornerShape(12.dp))
                        .clickable(enabled = c == null && i == index) {
                            chosen = oi
                            if (right) correct++
                        }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(rich(text), fontSize = 18.sp, color = fg, fontWeight = if (c != null && right) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                val c = chosen
                if (c != null) {
                    val ok = sq.options[c].second
                    Text(if (ok) "Rätt!" else "Inte riktigt.", fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        color = if (ok) Palette.Kan else Palette.KanInte, modifier = Modifier.padding(top = 12.dp))
                    if (sq.q.why.isNotBlank()) Text(rich(sq.q.why), fontSize = 15.sp, color = Palette.Ink, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(16.dp))
                    BigButton(if (i + 1 < questions.size) "Nästa fråga" else "Se resultat") {
                        if (i != index) return@BigButton
                        if (index + 1 < questions.size) { index++; chosen = null }
                        else {
                            done = true
                            onScore(if (questions.isEmpty()) 0 else correct * 100 / questions.size)
                        }
                    }
                }
            }
        }
    }
}
