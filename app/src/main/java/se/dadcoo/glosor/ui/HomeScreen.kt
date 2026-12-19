package se.dadcoo.glosor.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import se.dadcoo.glosor.R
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import se.dadcoo.glosor.data.Deck
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.streak
import se.dadcoo.glosor.learn.DayPlan
import se.dadcoo.glosor.learn.Planner
import se.dadcoo.glosor.learn.Scheduler
import se.dadcoo.glosor.reminders.Reminders
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onStart: (DayPlan) -> Unit,
    onOpenDeck: (String) -> Unit,
    onImport: (uris: List<Uri>, text: String?) -> Unit,
    onManual: () -> Unit,
    onSettings: () -> Unit,
    onLookup: () -> Unit,
    onGeo: () -> Unit = {},
    onGrammar: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val data by repo.state.collectAsState()
    var sheet by remember { mutableStateOf(false) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    // Ge alla listor (även äldre) förklaringar och exempelmeningar ur den inbyggda ordboken
    LaunchedEffect(Unit) {
        try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            repo.state.value.decks.filter { d -> se.dadcoo.glosor.data.Dictionary.supported(d.lang) && d.words.any { se.dadcoo.glosor.data.Dictionary.needs(it) } }.forEach { deck ->
                val e = se.dadcoo.glosor.data.Dictionary.enrich(ctx, deck)
                repo.update { d -> d.copy(decks = d.decks.map { dk ->
                    if (dk.id != deck.id) dk else dk.copy(words = dk.words.map { w ->
                        if (!se.dadcoo.glosor.data.Dictionary.needs(w)) w else e.words.firstOrNull { it.id == w.id }?.let { x ->
                            se.dadcoo.glosor.data.Dictionary.merge(w, x)
                        } ?: w
                    })
                }) }
            }
        } } catch (e: Throwable) { android.util.Log.w("Glosor", "Ordboksuppslag misslyckades", e) }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Reminders.scheduleDaily(ctx) }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(ctx) && data.settings.remindersOn && !data.settings.askedNotifications) {
            repo.updateSettings { it.copy(askedNotifications = true) }
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = photoUri
        if (ok && u != null) onImport(listOf(u), null)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        if (uris.isNotEmpty()) onImport(uris, null)
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(listOf(uri), null)
    }

    val plans = remember(data) { Planner.today(data) }
    val decks = data.decks.filter { !it.archived }
    val st = streak(data.practiceDays)

    Box(Modifier.fillMaxSize().background(Palette.Desk)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    Image(painterResource(R.drawable.waves), null, Modifier.fillMaxWidth().height(40.dp).align(Alignment.BottomCenter),
                        contentScale = ContentScale.FillBounds)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                        Image(painterResource(R.drawable.dolphin), null, Modifier.size(78.dp, 43.dp))
                        // Titeln på en rad: krymper texten om skärmen är smal (eller teckenstorleken stor)
                        var titleSize by remember { mutableStateOf(38f) }
                        Text("Delfinplugg", fontFamily = Hand, fontSize = titleSize.sp, color = Palette.Deep,
                            maxLines = 1, softWrap = false,
                            onTextLayout = { if (it.didOverflowWidth && titleSize > 20f) titleSize -= 2f },
                            modifier = Modifier.weight(1f).padding(start = 2.dp))
                        if (st > 0) Text("🌊 $st", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ocean,
                            maxLines = 1, softWrap = false, modifier = Modifier.padding(end = 2.dp))
                        // Uppslag finns i den stora rutan under rubriken
                        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Inställningar", tint = Palette.Deep) }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Foam).clickable(onClick = onLookup)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, null, tint = Palette.Ocean)
                    Text("  Slå upp ett ord – svenska, engelska, franska", color = Palette.Pencil)
                }
            }
            item {
                // Grammatik: tre fördjupningsdelar
                val due = remember(data.grammarScores) {
                    data.grammarScores.count { se.dadcoo.glosor.data.Grammar.needsReview(it.value) }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Foam).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("📚  Grammatik", fontWeight = FontWeight.SemiBold, color = Palette.Deep, modifier = Modifier.weight(1f))
                        if (due > 0) Text("$due att repetera", fontSize = 13.sp, color = Palette.Osaker)
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        se.dadcoo.glosor.data.Grammar.LANGS.forEach { (code, name) ->
                            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.Paper).clickable { onGrammar(code) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)) { Text(name, color = Palette.Ocean) }
                        }
                    }
                }
            }
            item {
                // Geografi: världens länder och huvudstäder på en jordglob
                val geoDue = remember(data.geo.reviews) { se.dadcoo.glosor.ui.geo.geoDueCount(data.geo) }
                val today = se.dadcoo.glosor.learn.Scheduler.today()
                val hw = data.geo.homework.filter { (it.testDay ?: Long.MAX_VALUE) >= today }.minByOrNull { it.testDay ?: Long.MAX_VALUE }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Foam).clickable(onClick = onGeo).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🌍", fontSize = 30.sp, modifier = Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Geografi", fontWeight = FontWeight.SemiBold, color = Palette.Deep)
                        Text(
                            when {
                                hw != null && hw.testDay != null -> "Läxa: ${hw.title} · förhör " + when (val left = hw.testDay - today) {
                                    0L -> "i dag"; 1L -> "i morgon"; else -> "om $left dagar"
                                }
                                hw != null -> "Läxa: ${hw.title}"
                                else -> "Länder, huvudstäder och flaggor"
                            },
                            fontSize = 13.sp, color = Palette.Pencil,
                        )
                    }
                    if (geoDue > 0) Text("$geoDue att repetera", fontSize = 13.sp, color = Palette.Osaker)
                }
            }
            if (decks.isEmpty()) {
                item { EmptyHome { sheet = true } }
            }
            if (plans.isNotEmpty()) {
                item { SectionTitle("I dag") }
                items(plans, key = { (it.deck?.id ?: "review") + it.kind }) { p -> PlanCard(p, onStart) }
            } else if (decks.isNotEmpty()) {
                item {
                    PaperCard(Modifier.fillMaxWidth(), seed = 77, elevation = 4.dp, ruled = false) {
                        Text("✓ Allt är tränat för i dag. Snyggt!", Modifier.padding(18.dp), fontFamily = Hand, fontSize = 22.sp, color = Palette.Ocean)
                    }
                }
            }
            if (decks.isNotEmpty()) {
                item { SectionTitle("Mina gloslistor") }
                items(decks, key = { it.id }) { d -> DeckCard(d) { onOpenDeck(d.id) } }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { sheet = true },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Nya glosor") },
            containerColor = Palette.Ocean, contentColor = androidx.compose.ui.graphics.Color.White,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        )
    }

    if (sheet) {
        ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = Palette.Paper) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Lägg till veckans glosor", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Spacer(Modifier.height(10.dp))
                SheetOption("📷", "Fota läxan", "Ta en bild på gloslistan") {
                    sheet = false
                    val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
                    val f = File(dir, "glosor-${System.currentTimeMillis()}.jpg")
                    val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                    photoUri = u
                    camera.launch(u)
                }
                SheetOption("🖼️", "Välj bild", "Skärmdump eller foto från galleriet") {
                    sheet = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SheetOption("📄", "Välj fil", "PDF, textfil eller CSV") {
                    sheet = false
                    file.launch(arrayOf("application/pdf", "text/*", "image/*", "application/csv", "text/csv"))
                }
                SheetOption("✍️", "Skriv in själv", "Fyll i ord och översättning rad för rad") {
                    sheet = false
                    onManual()
                }
                SheetOption("📋", "Klistra in text", "En glosa per rad, t.ex. adventure - äventyr") {
                    sheet = false
                    onImport(emptyList(), "")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(t: String) {
    Text(t.uppercase(), fontSize = 12.sp, letterSpacing = 1.6.sp, color = Palette.Pencil, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun SheetOption(icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 28.sp, modifier = Modifier.width(48.dp))
        Column {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(sub, fontSize = 13.sp, color = Palette.Pencil)
        }
    }
}

@Composable
private fun EmptyHome(onAdd: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 30.dp)) {
        Image(painterResource(R.drawable.dolphin), null, Modifier.size(220.dp, 121.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Tones.KanInte to "äventyr", Tones.Osaker to "glad", Tones.Kan to "hav").forEachIndexed { i, (t, word) ->
                PaperCard(Modifier.size(96.dp, 70.dp).rotate(listOf(-4f, 1.5f, 4f)[i]), seed = i, elevation = 5.dp,
                    paper = t.paper, accent = t.accent) {
                    Text(word, Modifier.align(Alignment.Center), fontFamily = Hand, fontSize = 22.sp, color = t.accent)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("Fota veckans gloslista så gör appen gloskort av den – och påminner när det är dags att träna.",
            textAlign = TextAlign.Center, color = Palette.Ink, modifier = Modifier.padding(horizontal = 12.dp))
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
            shape = RoundedCornerShape(14.dp)) { Text("Lägg till glosor", fontSize = 17.sp) }
    }
}

@Composable
private fun PlanCard(p: DayPlan, onStart: (DayPlan) -> Unit) {
    PaperCard(Modifier.fillMaxWidth(), seed = p.title.length + p.cards, elevation = 6.dp) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.deck?.title ?: "Alla listor", fontSize = 13.sp, color = Palette.Pencil, modifier = Modifier.weight(1f))
                Text("≈ ${p.minutes} min · ${p.cards} kort", fontSize = 13.sp, color = Palette.Pencil)
            }
            Spacer(Modifier.height(10.dp))
            Text(p.title, fontFamily = Hand, fontSize = 30.sp, color = Palette.Ink)
            Text(p.hint, fontSize = 14.sp, color = Palette.Pencil)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onStart(p) },
                colors = ButtonDefaults.buttonColors(containerColor = if (p.done) Palette.DeskDark else Palette.Ocean,
                    contentColor = if (p.done) Palette.Ink else androidx.compose.ui.graphics.Color.White),
                shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text(if (p.done) "✓ Klart i dag – kör igen" else "Starta", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun DeckCard(d: Deck, onClick: () -> Unit) {
    val ready = Scheduler.readiness(d)
    PaperCard(Modifier.fillMaxWidth().clickable(onClick = onClick), seed = d.id.hashCode(), elevation = 3.dp, ruled = false) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.title, fontFamily = Hand, fontSize = 26.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                Text("${d.words.size} ord · ${LANGS[d.lang] ?: ""}", fontSize = 13.sp, color = Palette.Pencil)
            }
            d.testDay?.let { t ->
                val left = t - Scheduler.today()
                val txt = when {
                    left < 0 -> "Förhör var ${formatDay(t)}"
                    left == 0L -> "Förhör i dag!"
                    left == 1L -> "Förhör i morgon"
                    else -> "Förhör ${formatDay(t)}"
                }
                Text(txt, fontSize = 13.sp, color = if (left in 0..1) Palette.Margin else Palette.Pencil)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ready }, color = Palette.Kan, trackColor = Palette.DeskDark,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            Row(Modifier.padding(top = 4.dp)) {
                Text("${(ready * 100).toInt()} % redo för förhöret", fontSize = 12.sp, color = Palette.Pencil, modifier = Modifier.weight(1f))
                Text("Kan på riktigt: ${Scheduler.knownCount(d)}/${d.words.size} ⭐", fontSize = 12.sp, color = Palette.Ocean)
            }
        }
    }
}
