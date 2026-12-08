package se.dadcoo.glosor.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import se.dadcoo.glosor.data.frDisplayArticle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import se.dadcoo.glosor.data.Dictionary
import se.dadcoo.glosor.learn.Scheduler
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.Word
import se.dadcoo.glosor.learn.Kind
import se.dadcoo.glosor.learn.Planner
import java.time.LocalDate
import java.util.UUID

@Composable
fun DeckScreen(
    deckId: String,
    speaker: Speaker,
    onBack: () -> Unit,
    onStudy: (Kind) -> Unit,
    onAddMore: () -> Unit,
) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val data by repo.state.collectAsState()
    val deck = data.decks.firstOrNull { it.id == deckId }
    if (deck == null) { androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }; return }

    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Word?>(null) }
    val plan = Planner.planFor(deck)
    var tab by remember { mutableStateOf(0) }
    val known = Scheduler.knownCount(deck)

    // Hämta förklaringar, exempel och synonymer ur den inbyggda ordboken för nya ord
    LaunchedEffect(deck.words.count { Dictionary.needs(it) }) {
        if (Dictionary.supported(deck.lang) && deck.words.any { Dictionary.needs(it) }) {
            val enriched = withContext(Dispatchers.Default) { Dictionary.enrich(ctx, deck) }
            repo.update { d -> d.copy(decks = d.decks.map { dk ->
                if (dk.id != deck.id) dk else dk.copy(words = dk.words.map { w ->
                    if (!Dictionary.needs(w)) w else enriched.words.firstOrNull { it.id == w.id }?.let { e ->
                        Dictionary.merge(w, e)
                    } ?: w
                })
            }) }
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text(deck.title, fontFamily = Hand, fontSize = 30.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Mer") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Byt namn") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Lägg till fler glosor") }, onClick = { menu = false; onAddMore() })
                    DropdownMenuItem(text = { Text(if (deck.archived) "Visa på startsidan" else "Arkivera") },
                        onClick = { menu = false; repo.upsertDeck(deck.copy(archived = !deck.archived)) })
                    DropdownMenuItem(text = { Text("Ta bort listan", color = Palette.KanInte) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }

        TabRow(selectedTabIndex = tab, containerColor = Palette.Desk, contentColor = Palette.Ocean,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), color = Palette.Ocean) }) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Glosor") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Djupförståelse") })
        }
        if (tab == 1) {
            DeepTab(deck, speaker, onEdit = { editing = it }, onPickSense = { w, i ->
                repo.updateWord(deck.id, w.copy(senseIdx = i))
            })
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Förhör: ", color = Palette.Pencil)
                    AssistChip(onClick = {
                        val d = deck.testDay?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()
                        DatePickerDialog(ctx, { _, y, m, day -> repo.upsertDeck(deck.copy(testDay = LocalDate.of(y, m + 1, day).toEpochDay())) },
                            d.year, d.monthValue - 1, d.dayOfMonth).show()
                    }, label = { Text(deck.testDay?.let { formatDay(it) } ?: "Välj datum") })
                    if (deck.testDay != null) TextButton(onClick = { repo.upsertDeck(deck.copy(testDay = null)) }) { Text("Ta bort") }
                }
                PaperCard(Modifier.fillMaxWidth().padding(vertical = 8.dp), seed = 31, elevation = 5.dp) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Dagens pass", fontSize = 12.sp, color = Palette.Pencil)
                        Text(plan.title, fontFamily = Hand, fontSize = 28.sp, color = Palette.Ink)
                        Text(plan.hint, fontSize = 14.sp, color = Palette.Pencil)
                        Spacer(Modifier.height(10.dp))
                        BigButtonInline(if (plan.done) "✓ Klart i dag – kör igen" else "Starta") { onStudy(plan.kind) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text("Fler sätt att öva", fontSize = 12.sp, color = Palette.Pencil, modifier = Modifier.weight(1f))
                    androidx.compose.material3.FilterChip(
                        selected = data.settings.spellingMode,
                        onClick = { repo.updateSettings { it.copy(spellingMode = !it.spellingMode) } },
                        label = { Text("✍️ Stavningsläge") },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onStudy(Kind.ALL) }, modifier = Modifier.weight(1f)) { Text("Hela listan", fontSize = 13.sp) }
                    OutlinedButton(onClick = { onStudy(Kind.SPELL) }, modifier = Modifier.weight(1f)) { Text("Stava", fontSize = 13.sp) }
                    OutlinedButton(onClick = { onStudy(Kind.MOCK) }, modifier = Modifier.weight(1f)) { Text("Förhör", fontSize = 13.sp) }
                }
                PaperCard(Modifier.fillMaxWidth().padding(top = 12.dp), seed = 57, elevation = 2.dp, ruled = false) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Kan på riktigt: $known av ${deck.words.size}", fontFamily = Hand, fontSize = 24.sp, color = Palette.Ocean)
                        Text("Ett ord kan man först när alla sju prickarna är gröna:", fontSize = 12.sp, color = Palette.Pencil)
                        Text(se.dadcoo.glosor.data.Checkpoint.values().joinToString(" · ") { it.short }, fontSize = 12.sp, color = Palette.Ink)
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(Tones.Ny, Tones.KanInte, Tones.Osaker, Tones.Kan).forEach { t ->
                                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(t.paper).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                    Text(t.label, fontSize = 11.sp, color = t.accent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
            items(deck.words, key = { it.id }) { w ->
                WordRow(w, onSpeak = { speaker.speak(w.term, deck.lang) }, onClick = { editing = w })
            }
            item {
                TextButton(onClick = {
                    editing = Word(UUID.randomUUID().toString(), "", "")
                }) { Text("+ Lägg till glosa") }
                Spacer(Modifier.height(40.dp))
            }
        }
    }

    editing?.let { w ->
        val isNew = deck.words.none { it.id == w.id }
        var term by remember(w.id) { mutableStateOf(w.term) }
        var tr by remember(w.id) { mutableStateOf(w.translation) }
        var ex by remember(w.id) { mutableStateOf(w.example) }
        var own by remember(w.id) { mutableStateOf(w.ownSentence) }
        var expl by remember(w.id) { mutableStateOf(w.explanation) }
        var syn by remember(w.id) { mutableStateOf(w.extraSynonyms.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (isNew) "Ny glosa" else "Redigera glosa") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(term, { term = it }, label = { Text(LANGS[deck.lang] ?: "Ord") }, singleLine = true)
                    OutlinedTextField(tr, { tr = it }, label = { Text("Svenska") }, singleLine = true)
                    OutlinedTextField(ex, { ex = it }, label = { Text("Mening på kortet (valfri)") })
                    OutlinedTextField(own, { own = it }, label = { Text("Egen mening") })
                    OutlinedTextField(expl, { expl = it }, label = { Text("Egen förklaring (valfri)") })
                    OutlinedTextField(syn, { syn = it }, label = { Text("Synonymer, kommaseparerade") })
                    if (!isNew) {
                        Text("När kan man verkligen glosan?", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        w.checkpoints().forEach { (cp, ok) ->
                            Text((if (ok) "✅ " else "⬜ ") + cp.label, fontSize = 14.sp, color = if (ok) Palette.Kan else Palette.Pencil)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (term.isNotBlank() && tr.isNotBlank()) {
                        val termChanged = term.trim() != w.term
                        val nw = w.copy(term = term.trim(), translation = tr.trim(), example = ex.trim(), ownSentence = own.trim(),
                            explanation = expl.trim(), extraSynonyms = syn.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                            lookedUp = w.lookedUp && !termChanged)
                        repo.upsertDeck(deck.copy(words = if (isNew) deck.words + nw else deck.words.map { if (it.id == w.id) nw else it }))
                    }
                    editing = null
                }) { Text("Spara") }
            },
            dismissButton = {
                Row {
                    if (!isNew) TextButton(onClick = {
                        repo.upsertDeck(deck.copy(words = deck.words.filterNot { it.id == w.id })); editing = null
                    }) { Text("Ta bort", color = Palette.KanInte) }
                    TextButton(onClick = { editing = null }) { Text("Avbryt") }
                }
            },
        )
    }

    if (renaming) {
        var name by remember { mutableStateOf(deck.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Byt namn") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { repo.upsertDeck(deck.copy(title = name.ifBlank { deck.title })); renaming = false }) { Text("Spara") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Avbryt") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Ta bort \"${deck.title}\"?") },
            text = { Text("Alla glosor och all träningshistorik för listan försvinner.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; repo.deleteDeck(deck.id); onBack() }) { Text("Ta bort", color = Palette.KanInte) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Avbryt") } },
        )
    }
}

@Composable
private fun WordRow(w: Word, onSpeak: () -> Unit, onClick: () -> Unit) {
    val tone = toneFor(w)
    PaperCard(Modifier.fillMaxWidth().clickable(onClick = onClick), seed = w.id.hashCode(), elevation = 2.dp, ruled = false,
        paper = tone.paper, accent = tone.accent) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(buildAnnotatedString {
                    w.frDisplayArticle()?.let { art ->
                        withStyle(SpanStyle(color = if (w.gender == "f") Palette.Fem else Palette.Masc)) { append("$art ") }
                    }
                    append(w.term)
                }, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink)
                Text(w.translation, fontFamily = Hand, fontSize = 18.sp, color = Palette.Ocean)
            }
            MasteryDots(w)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onSpeak), contentAlignment = Alignment.Center) {
                Text("🔊", fontSize = 16.sp)
            }
        }
    }
}

/** De sju punkterna för "När kan man verkligen en glosa?" – alla gröna = kunskap. */
@Composable
fun MasteryDots(w: Word) {
    val checks = w.checkpoints()
    val all = checks.all { it.second }
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (all) Text("⭐", fontSize = 13.sp)
        checks.forEach { (_, ok) ->
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Palette.Kan else Palette.DeskDark))
        }
    }
}

/** Fliken Djupförståelse: förklaring, ordet i sammanhang, synonymer, egen mening, andra betydelser. */
@Composable
private fun DeepTab(deck: se.dadcoo.glosor.data.Deck, speaker: Speaker, onEdit: (Word) -> Unit, onPickSense: (Word, Int) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (deck.lang == "fra") item {
            Text("Franska: genus (le/la) och synonymer kommer från den inbyggda ordboken, betydelsen står på engelska. Lägg gärna till en egen förklaring och mening via ✏️.",
                fontSize = 13.sp, color = Palette.Pencil)
        } else if (deck.lang != "eng") item {
            Text("Den inbyggda ordboken finns för engelska och franska. Lägg till egen förklaring och mening via ✏️.",
                fontSize = 13.sp, color = Palette.Pencil)
        }
        items(deck.words, key = { it.id }) { w ->
            var more by remember(w.id) { mutableStateOf(false) }
            val tone = toneFor(w)
            PaperCard(Modifier.fillMaxWidth(), seed = w.id.hashCode() + 3, elevation = 3.dp, ruled = false,
                paper = tone.paper, accent = tone.accent) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.term, fontFamily = Hand, fontSize = 28.sp, color = Palette.Ink)
                        w.sense?.pos?.takeIf { it.isNotBlank() }?.let {
                            Text("  $it", fontSize = 13.sp, color = Palette.Pencil, fontStyle = FontStyle.Italic)
                        }
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.size(36.dp).clip(CircleShape).clickable { speaker.speak(w.term, deck.lang, slow = true) },
                            contentAlignment = Alignment.Center) { Text("🐢") }
                        Box(Modifier.size(36.dp).clip(CircleShape).clickable { speaker.speak(w.term, deck.lang) },
                            contentAlignment = Alignment.Center) { Text("🔊") }
                        Box(Modifier.size(36.dp).clip(CircleShape).clickable { onEdit(w) },
                            contentAlignment = Alignment.Center) { Text("✏️") }
                    }
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ocean)
                    GenderLine(w)
                    val expl = w.explanation.ifBlank { w.sense?.definition ?: "" }
                    if (expl.isNotBlank()) {
                        Label("Betyder")
                        Text(expl, fontSize = 15.sp, color = Palette.Ink)
                    }
                    val sentences = w.contextSentences().filter { it != w.ownSentence }.take(4)
                    if (sentences.isNotEmpty()) {
                        Label("I ett sammanhang")
                        sentences.forEach { ex ->
                            Row(Modifier.clickable { speaker.speak(ex, deck.lang) }.padding(vertical = 2.dp)) {
                                Text("“", color = Palette.Margin, fontFamily = Hand, fontSize = 20.sp)
                                Text(highlight(ex, w.term), fontStyle = FontStyle.Italic, fontSize = 15.sp, color = Palette.Pencil)
                            }
                        }
                    }
                    val syn = w.allSynonyms()
                    if (syn.isNotEmpty()) {
                        Label("Synonymer")
                        Text(syn.joinToString(", "), fontSize = 15.sp, color = Palette.Ocean)
                    }
                    Label("Min mening")
                    Text(w.ownSentence.ifBlank { "Ingen än – den kommer i ett träningspass." },
                        fontFamily = Hand, fontSize = 19.sp, color = if (w.ownSentence.isBlank()) Palette.Pencil else Palette.Ink)
                    if (w.senses.size > 1) {
                        TextButton(onClick = { more = !more }) { Text(if (more) "Dölj andra betydelser" else "Andra betydelser (${w.senses.size - 1})") }
                        if (more) w.senses.forEachIndexed { i, sense ->
                            if (i != w.senseIdx) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Text("(${sense.pos}) ${sense.definition}", fontSize = 13.sp, color = Palette.Pencil, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onPickSense(w, i) }) { Text("Välj") }
                            }
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MasteryDots(w)
                        Text("  " + w.checkpoints().count { it.second } + " av 7", fontSize = 12.sp, color = Palette.Pencil)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
private fun Label(t: String) {
    Text(t.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = Palette.Pencil, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun BigButtonInline(text: String, onClick: () -> Unit) {
    androidx.compose.material3.Button(
        onClick = onClick,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(50.dp),
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}
