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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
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
                Text("Fler sätt att öva", fontSize = 12.sp, color = Palette.Pencil, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onStudy(Kind.ALL) }, modifier = Modifier.weight(1f)) { Text("Hela listan", fontSize = 13.sp) }
                    OutlinedButton(onClick = { onStudy(Kind.SPELL) }, modifier = Modifier.weight(1f)) { Text("Stava", fontSize = 13.sp) }
                    OutlinedButton(onClick = { onStudy(Kind.MOCK) }, modifier = Modifier.weight(1f)) { Text("Förhör", fontSize = 13.sp) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${deck.words.size} glosor", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("● läsa ● översätta ● stava ● mening ● minnas", fontSize = 10.sp, color = Palette.Pencil)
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
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (isNew) "Ny glosa" else "Redigera glosa") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(term, { term = it }, label = { Text(LANGS[deck.lang] ?: "Ord") }, singleLine = true)
                    OutlinedTextField(tr, { tr = it }, label = { Text("Svenska") }, singleLine = true)
                    OutlinedTextField(ex, { ex = it }, label = { Text("Exempelmening (valfri)") })
                    OutlinedTextField(own, { own = it }, label = { Text("Egen mening") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (term.isNotBlank() && tr.isNotBlank()) {
                        val nw = w.copy(term = term.trim(), translation = tr.trim(), example = ex.trim(), ownSentence = own.trim())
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
    PaperCard(Modifier.fillMaxWidth().clickable(onClick = onClick), seed = w.id.hashCode(), elevation = 2.dp, ruled = false) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(w.term, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink)
                Text(w.translation, fontFamily = Hand, fontSize = 18.sp, color = Palette.Green)
            }
            MasteryDots(w)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onSpeak), contentAlignment = Alignment.Center) {
                Text("🔊", fontSize = 16.sp)
            }
        }
    }
}

/** De fem kontrollpunkterna för "när kan man en glosa": läsa, översätta, stava, mening, minnas. */
@Composable
fun MasteryDots(w: Word) {
    val checks = listOf(
        w.forsta.step >= 2,
        w.producera.step >= 2,
        w.spelledOk > 0,
        w.ownSentence.isNotBlank(),
        w.producera.step >= 5 && w.forsta.step >= 4,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        checks.forEach { ok ->
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (ok) Palette.Kan else Palette.DeskDark))
        }
    }
}

@Composable
private fun BigButtonInline(text: String, onClick: () -> Unit) {
    androidx.compose.material3.Button(
        onClick = onClick,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Palette.Green),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(50.dp),
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}
