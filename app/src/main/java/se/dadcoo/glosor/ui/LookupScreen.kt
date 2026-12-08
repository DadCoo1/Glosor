package se.dadcoo.glosor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.Dictionary
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Lookup
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.Word
import se.dadcoo.glosor.data.genderLabel
import se.dadcoo.glosor.data.posCode
import java.util.UUID

private val LANG_LABEL = mapOf("swe" to "svenska", "eng" to "engelska", "fra" to "franska")

/** Slå upp ett ord på svenska, engelska eller franska: betydelse, översättning, sammanhang, synonymer, uttal. */
@Composable
fun LookupScreen(speaker: Speaker, initial: String = "", onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var field by remember { mutableStateOf(TextFieldValue(initial)) }
    var query by remember { mutableStateOf(initial) }
    var result by remember { mutableStateOf<Lookup.Result?>(null) }
    var suggestions by remember { mutableStateOf<List<Lookup.Suggestion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var addWord by remember { mutableStateOf<Triple<String, String, String>?>(null) } // term, översättning, språk
    val history = remember { mutableStateOf(listOf<String>()) }

    fun go(word: String) {
        field = TextFieldValue(word, androidx.compose.ui.text.TextRange(word.length))
        query = word
        suggestions = emptyList()
        focusManager.clearFocus()
    }

    LaunchedEffect(Unit) { if (initial.isEmpty()) try { focus.requestFocus() } catch (_: Exception) {} }
    LaunchedEffect(field.text) {
        val t = field.text
        if (t == query) return@LaunchedEffect
        delay(150)
        suggestions = withContext(Dispatchers.Default) { try { Lookup.suggest(ctx, t) } catch (e: Exception) { emptyList() } }
    }
    LaunchedEffect(query) {
        if (query.isBlank()) { result = null; return@LaunchedEffect }
        loading = true
        result = withContext(Dispatchers.Default) { try { Lookup.search(ctx, query) } catch (e: Exception) { null } }
        loading = false
        if (result?.empty == false) history.value = (listOf(query) + history.value.filter { it != query }).take(8)
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text("Slå upp", fontFamily = Hand, fontSize = 32.sp, color = Palette.Deep)
        }
        OutlinedTextField(
            value = field, onValueChange = { field = it },
            placeholder = { Text("Ord på svenska, engelska eller franska") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onSearch = { go(field.text) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            shape = RoundedCornerShape(14.dp),
        )
        AccentRow { ch -> field = insert(field, ch) }

        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (suggestions.isNotEmpty() && field.text != query) {
                item {
                    PaperCard(Modifier.fillMaxWidth(), seed = 5, elevation = 3.dp, ruled = false) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            suggestions.forEach { sgt ->
                                Row(Modifier.fillMaxWidth().clickable { go(sgt.word) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    Text(sgt.word, fontFamily = Hand, fontSize = 22.sp, modifier = Modifier.weight(1f))
                                    Text(LANG_LABEL[sgt.lang] ?: "", color = Palette.Pencil, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (loading) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Ocean) } }
            val r = result
            if (r != null && !loading) {
                if (r.empty) item {
                    Text("Hittade inget för \"${r.query}\". Prova grundformen (t.ex. \"run\" i stället för \"ran\").",
                        color = Palette.Pencil, modifier = Modifier.padding(8.dp))
                }
                r.sv?.let { h -> item { SvCard(h, speaker, ::go) } }
                r.en?.let { h -> item { EnCard(h, speaker, ::go) { term, tr -> addWord = Triple(term, tr, "eng") } } }
                r.fr?.let { h -> item { FrCard(h, speaker, ::go) { term, tr -> addWord = Triple(term, tr, "fra") } } }
            }
            if (result == null && !loading && suggestions.isEmpty()) item {
                Column(Modifier.padding(8.dp)) {
                    Text("Skriv ett ord, t.ex. äventyr, adventure eller aventure.", color = Palette.Pencil)
                    if (history.value.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Senaste", fontWeight = FontWeight.SemiBold)
                        history.value.forEach { h -> Text(h, Modifier.clickable { go(h) }.padding(vertical = 6.dp), fontFamily = Hand, fontSize = 22.sp) }
                    }
                }
            }
        }
    }

    // Lägg till ett uppslaget ord i en gloslista
    addWord?.let { (term, tr, lang) ->
        val decks = repo.state.collectAsState().value.decks.filter { it.lang == lang && !it.archived }
        AlertDialog(
            onDismissRequest = { addWord = null },
            title = { Text("Lägg till \"$term – $tr\"") },
            text = {
                Column {
                    if (decks.isEmpty()) Text("Du har ingen lista på ${LANG_LABEL[lang]} än. En ny lista skapas.")
                    decks.forEach { d ->
                        Text(d.title, Modifier.fillMaxWidth().clickable {
                            repo.upsertDeck(d.copy(words = d.words + Word(UUID.randomUUID().toString(), term, tr)))
                            android.widget.Toast.makeText(ctx, "Tillagt i ${d.title}", android.widget.Toast.LENGTH_SHORT).show()
                            addWord = null
                        }.padding(vertical = 10.dp), fontFamily = Hand, fontSize = 22.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.upsertDeck(se.dadcoo.glosor.data.Deck(UUID.randomUUID().toString(), "Uppslagna ord", lang,
                        System.currentTimeMillis(), null, listOf(Word(UUID.randomUUID().toString(), term, tr))))
                    android.widget.Toast.makeText(ctx, "Tillagt i Uppslagna ord", android.widget.Toast.LENGTH_SHORT).show()
                    addWord = null
                }) { Text("Ny lista") }
            },
            dismissButton = { TextButton(onClick = { addWord = null }) { Text("Avbryt") } },
        )
    }
}

@Composable
private fun AccentRow(onChar: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf("å", "ä", "ö", "é", "è", "ê", "à", "ç", "ô", "œ").forEach { k ->
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Palette.Foam).clickable { onChar(k) },
                contentAlignment = Alignment.Center) { Text(k, fontSize = 17.sp, color = Palette.Deep) }
        }
    }
}

@Composable
private fun Head(lang: String, title: String) {
    Text(title.uppercase(), fontSize = 11.sp, letterSpacing = 1.5.sp, color = Palette.Pencil, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Label(t: String) {
    Text(t.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = Palette.Pencil, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun Speak(text: String, lang: String, speaker: Speaker) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).clickable { speaker.speak(text, lang, slow = true) }, contentAlignment = Alignment.Center) { Text("🐢") }
        Box(Modifier.size(38.dp).clip(CircleShape).clickable { speaker.speak(text, lang) }, contentAlignment = Alignment.Center) { Text("🔊") }
    }
}

/** Klickbara ord (slår upp ordet). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Links(words: List<String>, onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        words.forEach { w ->
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.DeskDark).clickable { onClick(w.replace(Regex("\\([^)]*\\)"), "").trim()) }
                .padding(horizontal = 10.dp, vertical = 5.dp)) { Text(w, fontSize = 15.sp, color = Palette.Deep) }
        }
    }
}

@Composable
private fun Pair2(a: String, b: String, lang: String, speaker: Speaker) {
    Column(Modifier.padding(vertical = 3.dp).clickable { speaker.speak(a, lang) }) {
        Text(highlightPlain(a), fontStyle = FontStyle.Italic, fontSize = 15.sp, color = Palette.Ink)
        if (b.isNotBlank()) Text(b, fontSize = 14.sp, color = Palette.Pencil)
    }
}

private fun highlightPlain(s: String) = androidx.compose.ui.text.AnnotatedString(s)

@Composable
private fun SvCard(h: Lookup.SvHit, speaker: Speaker, go: (String) -> Unit) {
    PaperCard(Modifier.fillMaxWidth(), seed = h.word.hashCode(), elevation = 4.dp, ruled = false) {
        Column(Modifier.padding(16.dp)) {
            Head("swe", "Svenska")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.word, fontFamily = Hand, fontSize = 34.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                Speak(h.word, "swe", speaker)
            }
            h.entries.forEachIndexed { i, e ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                if (e.cls.isNotBlank() || e.comment.isNotBlank())
                    Text(listOf(e.cls, e.comment).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 13.sp, color = Palette.Pencil, fontStyle = FontStyle.Italic)
                if (e.definition.isNotBlank()) { Label("Betyder"); Text(e.definition, fontSize = 16.sp, color = Palette.Ink) }
                if (e.translations.isNotEmpty()) { Label("På engelska"); Links(e.translations, go) }
                if (e.examples.isNotEmpty()) { Label("I ett sammanhang"); e.examples.forEach { (a, b) -> Pair2(a, b, "swe", speaker) } }
                if (e.synonyms.isNotEmpty() && i == 0) { Label("Synonymer"); Links(e.synonyms, go) }
                if (e.inflections.isNotEmpty() && i == 0) { Label("Böjningar"); Text(e.inflections.joinToString(", "), fontSize = 14.sp, color = Palette.Ink) }
            }
            if (h.french.isNotEmpty()) { Label("På franska (via engelska)"); Links(h.french, go) }
        }
    }
}

@Composable
private fun EnCard(h: Lookup.EnHit, speaker: Speaker, go: (String) -> Unit, add: (String, String) -> Unit) {
    PaperCard(Modifier.fillMaxWidth(), seed = h.word.hashCode() + 1, elevation = 4.dp, ruled = false) {
        Column(Modifier.padding(16.dp)) {
            Head("eng", "Engelska")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.word, fontFamily = Hand, fontSize = 34.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                Speak(h.word, "eng", speaker)
            }
            val sv = h.entries.flatMap { it.translations }.distinct()
            if (sv.isNotEmpty()) { Label("På svenska"); Links(sv.take(8), go) }
            h.senses.take(3).forEachIndexed { i, s ->
                Label(if (i == 0) "Betyder (${s.pos})" else "Kan också betyda (${s.pos})")
                Text(s.definition, fontSize = 15.sp, color = Palette.Ink)
                val sents = (s.examples + (h.sentences[posCode(s.pos)] ?: emptyList()))
                    .filter { se.dadcoo.glosor.data.containsWord(it, h.word) }
                    .distinctBy { it.lowercase().replace(Regex("[^a-z]+"), " ").trim() }.take(if (i == 0) 3 else 1)
                sents.forEach { ex -> Pair2(ex, "", "eng", speaker) }
                if (s.synonyms.isNotEmpty()) Text("≈ " + s.synonyms.take(4).joinToString(", "), fontSize = 14.sp, color = Palette.Ocean)
            }
            val bi = h.entries.flatMap { it.examples }
            if (bi.isNotEmpty()) { Label("Exempel med översättning"); bi.take(4).forEach { (a, b) -> Pair2(a, b, "eng", speaker) } }
            if (h.french.isNotEmpty()) { Label("På franska"); Links(h.french, go) }
            sv.firstOrNull()?.let { first ->
                TextButton(onClick = { add(h.word, first.replace(Regex("\\([^)]*\\)"), "").trim()) }) { Text("+ Lägg till i gloslista") }
            }
        }
    }
}

@Composable
private fun FrCard(h: Lookup.FrHit, speaker: Speaker, go: (String) -> Unit, add: (String, String) -> Unit) {
    val art = when (h.gender) { "m" -> if (h.word.firstOrNull()?.let { it in "aeiouyhéèêàâîô" } == true) "l'" else "le"
                                "f" -> if (h.word.firstOrNull()?.let { it in "aeiouyhéèêàâîô" } == true) "l'" else "la"
                                else -> "" }
    PaperCard(Modifier.fillMaxWidth(), seed = h.word.hashCode() + 2, elevation = 4.dp, ruled = false) {
        Column(Modifier.padding(16.dp)) {
            Head("fra", "Franska")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    if (art.isNotEmpty() && Dictionary.frArticle(h.word) == null) {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = if (h.gender == "f") Palette.Fem else Palette.Masc))
                        append(if (art == "l'") art else "$art "); pop()
                    }
                    append(h.word)
                }, fontFamily = Hand, fontSize = 34.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                Speak((if (art.isNotEmpty() && art != "l'") "$art " else art) + h.word, "fra", speaker)
            }
            if (h.gender.isNotEmpty()) Text(genderLabel(h.gender), color = if (h.gender == "f") Palette.Fem else Palette.Masc, fontWeight = FontWeight.SemiBold)
            if (h.swedish.isNotEmpty()) { Label("På svenska (via engelska)"); Links(h.swedish, go) }
            if (h.english.isNotEmpty()) { Label("På engelska"); Links(h.english, go) }
            h.senses.take(3).forEachIndexed { i, s ->
                Label(if (i == 0) "Betyder (${s.pos}, på engelska)" else "Kan också betyda (${s.pos})")
                Text(s.definition, fontSize = 15.sp, color = Palette.Ink)
                if (s.synonyms.isNotEmpty()) Text("≈ " + s.synonyms.take(4).joinToString(", "), fontSize = 14.sp, color = Palette.Ocean)
            }
            val sv = h.swedish.firstOrNull()
            if (sv != null) TextButton(onClick = {
                val term = if (art.isNotEmpty() && art != "l'" && Dictionary.frArticle(h.word) == null) "$art ${h.word}"
                           else if (art == "l'") "l'${h.word}" else h.word
                add(term, sv)
            }) { Text("+ Lägg till i gloslista") }
        }
    }
}
