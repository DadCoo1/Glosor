package se.dadcoo.glosor.ui

import android.app.DatePickerDialog
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import se.dadcoo.glosor.data.Deck
import se.dadcoo.glosor.data.Dictionary
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.Word
import se.dadcoo.glosor.importer.GlosParser
import se.dadcoo.glosor.importer.Sources
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID

private data class EditRow(val key: Long, val term: String, val translation: String, val example: String = "")

private var rowKey = 0L
private fun newRow(t: String = "", tr: String = "", ex: String = "") = EditRow(rowKey++, t, tr, ex)

val SV: Locale = Locale("sv", "SE")
fun formatDay(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("EEE d MMM", SV))

/**
 * Läser in en gloslista (bild, PDF, text) och låter användaren rätta det som tolkats
 * innan listan sparas. Om [existingDeckId] anges läggs orden till i den listan.
 */
@Composable
fun ImportScreen(
    uris: List<Uri>,
    initialText: String?,
    existingDeckId: String? = null,
    manual: Boolean = false,
    onCancel: () -> Unit,
    onSaved: (deckId: String, learnNow: Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val existing = remember { existingDeckId?.let { repo.deck(it) } }

    var lang by remember { mutableStateOf(existing?.lang ?: repo.state.value.settings.lastLang) }
    var loading by remember { mutableStateOf(uris.isNotEmpty()) }
    var progress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var raw by remember { mutableStateOf(initialText ?: "") }
    var showRaw by remember { mutableStateOf(!manual && uris.isEmpty() && initialText.isNullOrBlank()) }
    val rows = remember { mutableStateListOf<EditRow>().apply { if (manual) repeat(3) { add(newRow()) } } }
    var saving by remember { mutableStateOf(false) }
    val unpaired = remember { mutableStateListOf<String>() }
    val today = LocalDate.now()
    var title by remember {
        mutableStateOf(existing?.title ?: "Vecka ${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}")
    }
    var testDay by remember {
        mutableStateOf<Long?>(existing?.testDay ?: today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY)).toEpochDay())
    }
    var ocrRun by remember { mutableIntStateOf(0) }

    fun applyParse(lines: List<String>) {
        val r = GlosParser.parse(lines)
        rows.clear(); rows.addAll(r.pairs.map { newRow(it.term, it.translation, it.example) })
        unpaired.clear(); unpaired.addAll(r.unpaired)
    }

    LaunchedEffect(ocrRun) {
        if (uris.isEmpty()) {
            if (!initialText.isNullOrBlank() && ocrRun == 0) applyParse(initialText.lines())
            return@LaunchedEffect
        }
        loading = true; error = null
        try {
            val lines = withContext(Dispatchers.Default) {
                uris.flatMap { u -> Sources.readLines(ctx, u, lang) { p -> scope.launch { progress = p } } }
            }
            raw = lines.joinToString("\n")
            applyParse(lines)
            if (rows.isEmpty() && unpaired.isEmpty()) error = "Hittade ingen text. Prova att fota rakt ovanifrån i bra ljus."
        } catch (e: SecurityException) {
            error = "Appen fick inte läsa filen. Välj bilden via \"Nya glosor → Välj bild\" i stället, eller skriv in glosorna."
            showRaw = true
        } catch (e: OutOfMemoryError) {
            error = "Bilden var för stor. Prova en skärmdump eller ett foto med lägre upplösning."
            showRaw = true
        } catch (e: Throwable) {
            error = "Kunde inte läsa in: ${e.message ?: e.javaClass.simpleName}"
            showRaw = true
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text(if (existing != null) "Lägg till glosor" else if (manual) "Skriv in glosor" else "Nya glosor", fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }

        if (loading) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                PaperCard(Modifier.width(260.dp).height(170.dp), seed = 3) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Palette.Ocean)
                        Spacer(Modifier.height(14.dp))
                        Text(progress.ifEmpty { "Läser in …" }, fontFamily = Hand, fontSize = 22.sp)
                    }
                }
                Text("Allt sker på telefonen – inget skickas iväg.", color = Palette.Pencil, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 20.dp))
            }
            return@Column
        }

        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                if (existing == null) {
                    OutlinedTextField(title, { title = it }, label = { Text("Namn på listan") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                }
                Text("Språket du lär dig", color = Palette.Pencil, fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LANGS.forEach { (code, name) ->
                        FilterChip(selected = lang == code, onClick = { lang = code }, label = { Text(name) })
                    }
                }
                if (uris.isNotEmpty()) TextButton(onClick = { ocrRun++ }) { Text("Läs om bilden som ${LANGS[lang]?.lowercase()}") }
                if (existing == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Glosförhör: ", color = Palette.Pencil)
                        AssistChip(onClick = {
                            val d = testDay?.let { LocalDate.ofEpochDay(it) } ?: today
                            DatePickerDialog(ctx, { _, y, m, day -> testDay = LocalDate.of(y, m + 1, day).toEpochDay() },
                                d.year, d.monthValue - 1, d.dayOfMonth).show()
                        }, label = { Text(testDay?.let { formatDay(it) } ?: "Inget datum") })
                        if (testDay != null) TextButton(onClick = { testDay = null }) { Text("Inget förhör") }
                    }
                }
                error?.let { Text(it, color = Palette.KanInte, modifier = Modifier.padding(vertical = 8.dp)) }

                if (unpaired.isNotEmpty()) {
                    PaperCard(Modifier.fillMaxWidth().padding(vertical = 10.dp), seed = 9, elevation = 3.dp, ruled = false) {
                        Column(Modifier.padding(14.dp)) {
                            Text("${unpaired.size} rader kunde inte delas upp i ord + översättning.",
                                fontWeight = FontWeight.SemiBold)
                            Text(unpaired.take(4).joinToString(" · "), color = Palette.Pencil, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                OutlinedButton(onClick = {
                                    rows.addAll(GlosParser.pairAlternating(unpaired).map { newRow(it.term, it.translation) }); unpaired.clear()
                                }) { Text("Varannan rad", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    rows.addAll(GlosParser.pairHalves(unpaired).map { newRow(it.term, it.translation) }); unpaired.clear()
                                }) { Text("Två kolumner", fontSize = 12.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { rows.addAll(unpaired.map { newRow(it) }); unpaired.clear() }) {
                                    Text("Lägg till ändå", fontSize = 12.sp)
                                }
                                TextButton(onClick = { unpaired.clear() }) { Text("Ignorera", fontSize = 12.sp) }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${rows.size} glosor", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val swapped = rows.map { it.copy(term = it.translation, translation = it.term) }
                        rows.clear(); rows.addAll(swapped)
                    }) { Text("⇄ Byt kolumner") }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(LANGS[lang] ?: "", Modifier.weight(1f), color = Palette.Pencil, fontSize = 12.sp)
                    Text("Svenska", Modifier.weight(1f).padding(start = 8.dp), color = Palette.Pencil, fontSize = 12.sp)
                    Spacer(Modifier.width(40.dp))
                }
            }
            itemsIndexed(rows, key = { _, r -> r.key }) { i, r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(r.term, { v -> rows[i] = r.copy(term = v) }, singleLine = true,
                        placeholder = { Text(if (i == 0) "adventure" else "", fontFamily = Hand) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                        textStyle = TextStyle(fontFamily = Hand, fontSize = 20.sp), modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(r.translation, { v -> rows[i] = r.copy(translation = v) }, singleLine = true,
                        placeholder = { Text(if (i == 0) "äventyr" else "", fontFamily = Hand) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = {
                            if (i == rows.lastIndex) rows.add(newRow())
                            focusManager.moveFocus(FocusDirection.Next)
                        }),
                        textStyle = TextStyle(fontFamily = Hand, fontSize = 20.sp), modifier = Modifier.weight(1f))
                    IconButton(onClick = { rows.removeAt(i) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.Close, "Ta bort", tint = Palette.Pencil)
                    }
                }
            }
            item {
                TextButton(onClick = { rows.add(newRow()) }) { Text("+ Lägg till glosa") }
                TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Dölj texten" else "Visa/klistra in text") }
                if (showRaw) {
                    Text("En glosa per rad, t.ex.  adventure - äventyr", color = Palette.Pencil, fontSize = 13.sp)
                    OutlinedTextField(raw, { raw = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                        label = { Text("Text") })
                    OutlinedButton(onClick = { applyParse(raw.lines()) }, modifier = Modifier.padding(top = 6.dp)) {
                        Text("Tolka texten")
                    }
                }
                Spacer(Modifier.height(80.dp))
            }
        }

        val valid = rows.filter { it.term.isNotBlank() && it.translation.isNotBlank() }
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            BigButton(when {
                saving -> "Sparar …"
                existing != null -> "Lägg till ${valid.size} glosor"
                else -> "Spara och börja lära in (${valid.size})"
            }) {
                if (valid.isEmpty() || saving) return@BigButton
                saving = true
                val words = valid.map { Word(UUID.randomUUID().toString(), it.term.trim(), it.translation.trim(), it.example.trim()) }
                val base = existing?.let { it.copy(words = it.words + words, lang = lang) } ?: Deck(
                    id = UUID.randomUUID().toString(), title = title.ifBlank { "Glosor" }, lang = lang,
                    createdAt = System.currentTimeMillis(), testDay = testDay, words = words,
                )
                scope.launch {
                    // Förklaringar, exempelmeningar och synonymer ur den inbyggda ordboken
                    val deck = try { withContext(Dispatchers.Default) { Dictionary.enrich(ctx, base) } } catch (e: Throwable) { base }
                    repo.upsertDeck(deck)
                    repo.updateSettings { it.copy(lastLang = lang) }
                    onSaved(deck.id, existing == null)
                }
            }
        }
    }
}
