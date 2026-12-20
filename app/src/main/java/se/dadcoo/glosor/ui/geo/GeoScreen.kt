package se.dadcoo.glosor.ui.geo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.Geo
import se.dadcoo.glosor.data.GeoArea2
import se.dadcoo.glosor.data.GeoCountry
import se.dadcoo.glosor.data.GeoData
import se.dadcoo.glosor.data.GeoDrill
import se.dadcoo.glosor.data.GeoHomework
import se.dadcoo.glosor.data.GeoLayerPrefs
import se.dadcoo.glosor.data.GeoProgress
import se.dadcoo.glosor.data.Grade
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.Review
import se.dadcoo.glosor.learn.AnswerCheck
import se.dadcoo.glosor.learn.Scheduler
import se.dadcoo.glosor.reminders.Reminders
import se.dadcoo.glosor.ui.Hand
import se.dadcoo.glosor.ui.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Länder där städernas invånare räknas som tätort */
private val NORDIC_TATORT = setOf("SE", "NO", "DK", "FI", "IS")

private const val C_TARGET = 0xFF4FC3D9.toInt()
private const val C_RIGHT = 0xFF7BC88F.toInt()
private const val C_WRONG = 0xFFF29AA5.toInt()
private const val C_UNSURE = 0xFFF6D36B.toInt()

/** Ett område (världsdel eller region) utifrån nyckeln, t.ex. "Europa/Norden". */
fun GeoData.area(key: String): GeoArea2 {
    if (key == Geo.WORLD.key) return Geo.WORLD
    if (key.startsWith("set:")) {
        val set = subsetFor(key) ?: return Geo.WORLD
        val region = key.substringAfter('/', "").ifBlank { null }
        if (region == null) {
            if (!key.startsWith("set:se-")) return GeoArea2(key, set.info.title, set.info.lon, set.info.lat, set.info.span) { it.iso in set.ids }
            val lats = set.units.map { it.ly }; val lons = set.units.map { it.lx }
            return GeoArea2(key, set.info.title, (lons.min() + lons.max()) / 2, (lats.min() + lats.max()) / 2,
                (lons.max() - lons.min()) + 6, (lats.max() - lats.min()) + 3.5) { it.iso in set.ids }
        }
        val us = set.units.filter { it.region == region }
        val lons = us.map { it.lx }; val lats = us.map { it.ly }
        val span = maxOf(6.0, (lons.max() - lons.min()) + 6)
        return GeoArea2(key, "${set.info.short}: $region", (lons.min() + lons.max()) / 2, (lats.min() + lats.max()) / 2, span,
            (lats.max() - lats.min()) + 3.5) {
            it.iso in set.ids && it.region == region
        }
    }
    for ((c, regions) in areas) {
        if (c.key == key) return c
        regions.firstOrNull { it.key == key }?.let { return it }
    }
    return Geo.WORLD
}

fun GeoData.subsetFor(areaKey: String) =
    if (areaKey.startsWith("set:")) subset(areaKey.removePrefix("set:").substringBefore('/')) else null

fun GeoData.members(area: GeoArea2, territories: Boolean) =
    subsetFor(area.key)?.units?.filter { area.members(it) } ?: countries.filter { area.members(it) && (territories || it.sovereign) }

/** Vilka övningar som passar området: landskap har ingen huvudstad, hav har varken flagga eller grannar på land. */
fun GeoData.drillsFor(areaKey: String): List<GeoDrill> {
    val set = subsetFor(areaKey) ?: return GeoDrill.entries
    return listOfNotNull(
        GeoDrill.POINT,
        GeoDrill.CAPITAL.takeIf { set.info.capitalLabel.isNotBlank() },
        GeoDrill.CAPITAL_COUNTRY.takeIf { set.info.capitalLabel.isNotBlank() },
        GeoDrill.NEIGHBORS.takeIf { !set.info.water },
    )
}

/** Toppvalet (chip-raden) som området hör till */
private fun topKey(areaKey: String) = when {
    areaKey.startsWith("set:se-") -> "Sverige"
    areaKey.startsWith("set:us-") -> "USA"
    areaKey.startsWith("set:ca-") -> "Kanada"
    areaKey.startsWith("set:eu-") -> "Europa"
    else -> areaKey.substringBefore('/')
}

private fun plural(c: GeoCountry?, n: Int) = when (c?.noun) {
    null, "" -> "$n länder"
    "landskap", "län" -> "$n ${c.noun}"
    "delstat" -> "$n delstater"
    "provins" -> "$n provinser och territorier"
    "hav" -> "$n hav, vikar och sund"
    else -> "$n ${c.noun}"
}

private fun drillTitle(dr: GeoDrill, sample: GeoCountry?) = when {
    sample?.isUnit != true -> dr.title
    dr == GeoDrill.POINT -> "Peka ut ${definite(sample)}"
    dr == GeoDrill.CAPITAL -> "Skriv ${capWord(sample)}"
    dr == GeoDrill.CAPITAL_COUNTRY -> "Vems ${sample.capLabel.lowercase()}?"
    dr == GeoDrill.NEIGHBORS -> "Grannar"
    else -> dr.title
}

/** "landskapet", "länet", "delstaten", "provinsen", "havet", "landet" */
private fun definite(c: GeoCountry?) = when (c?.noun) {
    null, "" -> "landet"
    "landskap" -> "landskapet"; "län" -> "länet"; "delstat" -> "delstaten"; "provins" -> "provinsen"; "hav" -> "havet"
    else -> c.noun
}

/** Huvudortens namn i en fråga: "huvudstaden", "residensstaden" */
private fun capWord(c: GeoCountry) = (c.capLabel.ifBlank { "Huvudstad" }).lowercase() + "en"


/** Antal övningar som är dags att repetera (för startsidan). */
fun geoDueCount(p: GeoProgress, now: Long = System.currentTimeMillis()) = p.reviews.values.count { it.dueAt <= now }

@Composable
fun GeoScreen(speaker: Speaker, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val app by repo.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    val data by produceState<GeoData?>(null) {
        value = try { withContext(Dispatchers.IO) { Geo.load(ctx) } } catch (e: Exception) {
            android.util.Log.e("Glosor", "Geodata", e); error = e.toString(); null
        }
    }
    val d = data
    error?.let { msg ->
        Column(Modifier.fillMaxSize().background(Palette.Desk).statusBarsPadding().padding(24.dp)) {
            Text("Kartan kunde inte laddas", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Deep)
            Text(msg, fontSize = 12.sp, color = Palette.Pencil, modifier = Modifier.padding(vertical = 12.dp))
            Button(onClick = onBack) { Text("Tillbaka") }
        }
        return
    }
    if (d == null) {
        Box(Modifier.fillMaxSize().background(Palette.Desk), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Palette.Ocean)
                Text("Laddar jordgloben …", Modifier.padding(top = 12.dp), color = Palette.Pencil)
            }
        }
        return
    }
    GeoContent(d, app.geo, repo, speaker, onBack)
}

private class DrillItem(val iso: String, val drill: GeoDrill, var retry: Boolean = false)

/** Ett övningspass: länder att fråga om, i ordning. Felsvar kommer tillbaka senare i passet. */
private class Session(val title: String, val items: MutableList<DrillItem>, val homeworkId: String?, val testDay: Long?) {
    var index by mutableIntStateOf(0)
    val total = items.size
    val results = mutableStateListOf<Pair<DrillItem, Grade>>()
    val current get() = items.getOrNull(index)
}

private fun buildSession(
    d: GeoData, p: GeoProgress, area: GeoArea2, drills: List<GeoDrill>, homework: GeoHomework?, max: Int = 20,
): Session {
    val now = System.currentTimeMillis()
    val members = d.members(area, p.includeTerritories)
    val pairs = drills.flatMap { dr ->
        members.filter { c ->
            when (dr) {
                GeoDrill.CAPITAL, GeoDrill.CAPITAL_COUNTRY -> c.capital != null
                GeoDrill.NEIGHBORS -> c.neighbors.any { d.unit(it) != null }
                // Kosovo saknar en riktig flagg-emoji (visas som bokstäverna XK)
                GeoDrill.FLAG, GeoDrill.DRAG_FLAGS -> c.hasFlagEmoji
                else -> true
            }
        }.map { DrillItem(it.iso, dr) }
    }
    if (p.maxMode) {
        // Maxläge: hela området i varje omgång, i slumpad ordning
        val list = (pairs.filter { it.drill != GeoDrill.DRAG_FLAGS }.shuffled() + pairs.filter { it.drill == GeoDrill.DRAG_FLAGS }.shuffled()).toMutableList()
        return Session((homework?.title ?: area.title) + " · maxläge", list, homework?.id, homework?.testDay)
    }
    val due = pairs.filter { p.review(it.iso, it.drill)?.let { r -> r.dueAt <= now } == true }
        .sortedBy { p.review(it.iso, it.drill)!!.dueAt }
    // Nya länder: de stora först, mikrostaterna sist
    val fresh = pairs.filter { p.review(it.iso, it.drill) == null }.sortedByDescending { d.unit(it.iso)?.area ?: 0.0 }.take(10)
    var chosen = (due + fresh).take(max)
    if (chosen.isEmpty()) {
        // Allt sitter just nu: extra träning med de osäkraste först
        chosen = pairs.sortedBy { p.review(it.iso, it.drill)?.step ?: 0 }.take(max)
    }
    // Blanda så att samma land inte kommer två gånger i rad
    // Dra-flaggor-frågorna samlas sist så att de blir hela omgångar
    val list = (chosen.filter { it.drill != GeoDrill.DRAG_FLAGS }.shuffled() + chosen.filter { it.drill == GeoDrill.DRAG_FLAGS }.shuffled()).toMutableList()
    return Session(homework?.title ?: area.title, list, homework?.id, homework?.testDay)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeoContent(d: GeoData, p: GeoProgress, repo: Repository, speaker: Speaker, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val globe = remember { GlobeState() }
    var areaKey by rememberSaveable { mutableStateOf(p.homework.firstOrNull { (it.testDay ?: Long.MAX_VALUE) >= Scheduler.today() }?.area ?: Geo.WORLD.key) }
    val area = remember(areaKey) { d.area(areaKey) }
    val continentKey = topKey(areaKey)
    val sub = remember(areaKey) { d.subsetFor(areaKey) }
    val overlay = remember(sub) { sub?.let { MapUnits(it.units, it.shapes, it.colorIndex, it.info.water) } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var layersOpen by remember { mutableStateOf(false) }
    // Läxor: lista, redigera/skapa (null = ny), radera (bekräftas)
    var homeworkList by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GeoHomework?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<GeoHomework?>(null) }
    var session by remember { mutableStateOf<Session?>(null) }
    val today = Scheduler.today()
    // Läxan för området: närmast kommande förhör, annars den senaste
    val homework = p.homework.filter { it.area == areaKey }.let { hs ->
        hs.filter { (it.testDay ?: Long.MAX_VALUE) >= today }.minByOrNull { it.testDay ?: Long.MAX_VALUE } ?: hs.maxByOrNull { it.createdAt }
    }
    val members = remember(areaKey, p.includeTerritories) { d.members(area, p.includeTerritories) }
    val memberSet = remember(members) { members.map { it.iso }.toSet() }

    // Körs också när man kommer tillbaka från en övning, så att kartan visar området igen
    LaunchedEffect(areaKey, session == null) {
        if (session != null) return@LaunchedEffect
        while (globe.width <= 1f) delay(16)
        if (areaKey == Geo.WORLD.key && globe.flat == 0f && globe.zoom == 1f) {
            // Jorden snurrar sakta när man kommer in
            globe.animateTo(Geo.WORLD.copy(lon = globe.lon + 40))
            return@LaunchedEffect
        }
        globe.animateTo(area)
    }

    val s = session
    if (s != null) {
        DrillScreen(d, p, s, globe, area, memberSet, overlay, repo, speaker, onClose = {
            session = null
            Reminders.scheduleTenMinuteCheck(ctx)
        })
        return
    }

    val layers = p.layers
    val progressColors = remember(p.reviews, layers.progress) {
        if (!layers.progress) emptyMap() else (d.countries + d.subsets.flatMap { it.units }).mapNotNull { c ->
            val rs = GeoDrill.entries.mapNotNull { p.review(c.iso, it) }
            if (rs.isEmpty()) null else c.iso to when (rs.minOf { it.lastGrade }) {
                Grade.KAN.ordinal -> C_RIGHT
                Grade.OSAKER.ordinal -> C_UNSURE
                else -> C_WRONG
            }
        }.toMap()
    }
    val style = MapStyle(
        layers = MapLayers(layers.names, layers.capitals, layers.cities, layers.flags, layers.rivers, layers.lakes, layers.mountains),
        focus = { it in memberSet || areaKey == Geo.WORLD.key },
        focusAll = areaKey == Geo.WORLD.key,
        highlight = progressColors + (selected?.let { mapOf(it to C_TARGET) } ?: emptyMap()),
    )

    Column(Modifier.fillMaxSize().background(Palette.Desk)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Tillbaka", tint = Palette.Deep) }
            Text("Geografi", fontFamily = Hand, fontSize = 30.sp, color = Palette.Deep, modifier = Modifier.weight(1f))
            TextButton(onClick = { homeworkList = true }) { Text("📅 Läxor", color = Palette.Deep) }
            TextButton(onClick = { layersOpen = true }) { Text("🗺️ Lager", color = Palette.Deep) }
        }
        // Världsdelar
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AreaChip("🌍 Världen", areaKey == Geo.WORLD.key) { areaKey = Geo.WORLD.key; selected = null }
            d.areas.forEach { (c, _) -> AreaChip(c.title, continentKey == c.key) { areaKey = c.key; selected = null } }
            AreaChip("🇸🇪 Sverige", continentKey == "Sverige") { areaKey = "set:se-landskap"; selected = null }
            AreaChip("🇺🇸 USA", continentKey == "USA") { areaKey = "set:us-states"; selected = null }
            AreaChip("🇨🇦 Kanada", continentKey == "Kanada") { areaKey = "set:ca-provinces"; selected = null }
        }
        // Regioner i vald världsdel, landskap/län i Sverige, delar av USA och Kanada
        val regions = d.areas.firstOrNull { it.first.key == continentKey }?.second.orEmpty()
        val setKey = areaKey.substringBefore('/')
        if (continentKey == "Sverige") {
            ChipRow {
                AreaChip("Landskap", setKey == "set:se-landskap", small = true) { areaKey = "set:se-landskap"; selected = null }
                AreaChip("Län", setKey == "set:se-lan", small = true) { areaKey = "set:se-lan"; selected = null }
            }
        } else if (regions.size > 1 || continentKey == "Europa") {
            ChipRow {
                AreaChip("Alla", areaKey == continentKey, small = true) { areaKey = continentKey; selected = null }
                if (continentKey == "Europa") AreaChip("🌊 Hav och vikar", setKey == "set:eu-seas", small = true) { areaKey = "set:eu-seas"; selected = null }
                regions.forEach { r -> AreaChip(r.title, areaKey == r.key, small = true) { areaKey = r.key; selected = null } }
            }
        }
        // Delar av en uppsättning: Götaland/Svealand/Norrland, Mellanvästern …
        val setRegions = sub?.info?.regions.orEmpty()
        if (setRegions.isNotEmpty()) {
            ChipRow {
                AreaChip("Alla", areaKey == setKey, small = true) { areaKey = setKey; selected = null }
                setRegions.forEach { r -> AreaChip(r, areaKey == "$setKey/$r", small = true) { areaKey = "$setKey/$r"; selected = null } }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            GlobeMap(globe, d, style, Modifier.fillMaxSize(), overlay = overlay, onTap = { iso -> selected = iso })
        }

        val sel = selected?.let { d.unit(it) }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Palette.Paper)
                .navigationBarsPadding().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            if (sel != null) {
                FactCard(d, sel, speaker, onClose = { selected = null }, onCountry = { selected = it })
            } else {
                PracticePanel(d, p, area, members, homework, today,
                    onStart = { drills -> session = buildSession(d, p, area, drills, homework) },
                    onMaxMode = { on -> repo.updateGeo { it.copy(maxMode = on) } },
                    onHomework = { if (homework != null) editing = homework else creating = true })
            }
        }
    }

    if (layersOpen) LayerSheet(p, repo) { layersOpen = false }
    if (homeworkList) HomeworkSheet(d, p, onDismiss = { homeworkList = false },
        onOpen = { hw -> homeworkList = false; areaKey = hw.area; selected = null },
        onEdit = { hw -> editing = hw },
        onDelete = { hw -> deleting = hw },
        onNew = { creating = true })
    if (creating || editing != null) HomeworkDialog(d, areaKey, editing,
        onDismiss = { creating = false; editing = null },
        onSave = { hw ->
            repo.updateGeo { g -> g.copy(homework = g.homework.filterNot { it.id == hw.id } + hw) }
            creating = false; editing = null
            if (!homeworkList) { areaKey = hw.area; selected = null }
        },
        onDelete = { hw -> deleting = hw })
    deleting?.let { hw ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Radera läxan \"${hw.title}\"?") },
            text = { Text("Läxan försvinner, men det du har övat på finns kvar.") },
            confirmButton = { TextButton(onClick = {
                repo.updateGeo { g -> g.copy(homework = g.homework.filterNot { it.id == hw.id }) }
                deleting = null; editing = null
            }) { Text("Radera", color = Palette.KanInte) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Avbryt") } },
        )
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun AreaChip(text: String, on: Boolean, small: Boolean = false, onClick: () -> Unit) {
    FilterChip(
        selected = on, onClick = onClick,
        label = { Text(text, fontSize = if (small) 13.sp else 14.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Palette.Ocean, selectedLabelColor = Color.White,
            containerColor = Palette.Foam, labelColor = Palette.Deep,
        ),
        border = null,
    )
}

private fun fmtPop(n: Long): String = when {
    n >= 1_000_000_000 -> String.format(Locale("sv", "SE"), "%.2f miljarder", n / 1e9)
    n >= 10_000_000 -> String.format(Locale("sv", "SE"), "%.0f miljoner", n / 1e6)
    n >= 1_000_000 -> String.format(Locale("sv", "SE"), "%.1f miljoner", n / 1e6)
    else -> Geo.formatNumber(n)
}

private fun fmtDay(day: Long): String =
    LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale("sv", "SE")))

/** Faktaruta om ett land med uttal på originalspråket. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactCard(d: GeoData, c: GeoCountry, speaker: Speaker, onClose: (() -> Unit)? = null, onCountry: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val tag = c.localeTag()
    var asked by remember(c.iso) { mutableIntStateOf(0) }
    // Kollas om varje gång man trycker på 🔊 (rösten kan ha laddats ner sedan sist)
    val voice = remember(c.iso, asked, speaker.ready) { speaker.voiceStatus(tag) }
    val failed = speaker.failedTag == tag
    fun say(text: String, fallback: String = text) { speaker.speakTag(text, tag, fallbackText = fallback); asked++ }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.flag, fontSize = 40.sp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(c.sv, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.Deep)
                if (c.local.isNotBlank() && c.local != c.sv)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { say(c.local, c.sv) }) {
                        Text(c.local, color = Palette.Ocean, fontSize = 16.sp)
                        Text("  🔊", fontSize = 16.sp)
                    }
                else Text("🔊 Lyssna", color = Palette.Ocean, modifier = Modifier.clickable { say(c.local.ifBlank { if (c.isUnit) c.sv else c.en }) })
            }
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Stäng", tint = Palette.Pencil) }
        }
        if (!c.sovereign && c.owner.isNotBlank()) Text("Hör till ${d.unit(c.owner)?.sv ?: c.owner}", color = Palette.Pencil, fontSize = 13.sp)
        c.capital?.let { cap ->
            Spacer(Modifier.height(10.dp))
            Text(c.capLabel.ifBlank { "Huvudstad" }.uppercase(), fontSize = 11.sp, letterSpacing = 1.4.sp, color = Palette.Pencil)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🏛️ ${cap.sv}", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Palette.Deep)
                if (cap.local.isNotBlank() && cap.local != cap.sv) Text("  (${cap.local})", color = Palette.Ocean)
                Text("  🔊", modifier = Modifier.clickable { say(cap.local.ifBlank { cap.sv }, cap.sv) }.padding(4.dp))
            }
            if (cap.pop > 0) Text("${fmtPop(cap.pop)} invånare", fontSize = 13.sp, color = Palette.Pencil)
        }
        if (c.capitalNote.isNotBlank()) Text("ℹ️ ${c.capitalNote}", fontSize = 13.sp, color = Palette.Pencil, modifier = Modifier.padding(top = 4.dp))
        val langName = Geo.languageName(tag.substringBefore('-'))
        val swedishOk = remember(asked, speaker.ready) { !tag.startsWith("sv") && speaker.voiceStatus("sv-SE") == Speaker.VoiceStatus.OK }
        val meanwhile = if (swedishOk) ", så namnet läses med svensk röst så länge" else ""
        if (voice == Speaker.VoiceStatus.NOT_DOWNLOADED || (failed && voice != Speaker.VoiceStatus.MISSING)) {
            Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.OsakerPaper).padding(10.dp)) {
                Text("Rösten för $langName är inte nedladdad$meanwhile.", fontSize = 13.sp, color = Palette.Deep)
                TextButton(onClick = { speaker.openVoiceDownload(ctx) }) { Text("📥 Ladda ner rösten för $langName") }
                Text("Välj $langName i listan och tryck på nedladdning. Kom sedan tillbaka och tryck på 🔊 igen.", fontSize = 12.sp, color = Palette.Pencil)
            }
        } else if (voice == Speaker.VoiceStatus.MISSING) {
            Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.OsakerPaper).padding(10.dp)) {
                Text("Telefonens talsyntes har ingen röst för $langName$meanwhile.", fontSize = 13.sp, color = Palette.Deep)
                Text("Tips: installera eller uppdatera Googles talsyntes (\"Speech Recognition & Synthesis\" / \"Taligenkänning och talsyntes\") och välj den som talmotor.",
                    fontSize = 12.sp, color = Palette.Pencil)
                TextButton(onClick = { speaker.openVoiceDownload(ctx) }) { Text("Öppna inställningar för talsyntes") }
            }
        }
        if (c.cities.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("STÖRSTA STÄDERNA", fontSize = 11.sp, letterSpacing = 1.4.sp, color = Palette.Pencil)
            Text(
                when {
                    c.iso in NORDIC_TATORT || c.iso.startsWith("LS-") || c.iso.startsWith("SE-") -> "Invånare i tätorten (sammanhängande bebyggelse)"
                    else -> "Invånare i staden enligt senaste officiella siffror"
                },
                fontSize = 11.sp, color = Palette.Pencil,
            )
            c.cities.forEachIndexed { i, city ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { say(city.local.ifBlank { city.sv }, city.sv) }) {
                    Text("${i + 1}. ${city.sv}", color = Palette.Deep)
                    if (city.local.isNotBlank() && city.local != city.sv) Text("  ${city.local}", color = Palette.Ocean, fontSize = 13.sp)
                    if (city.pop > 0) Text("  · ${fmtPop(city.pop)}", color = Palette.Pencil, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!c.isUnit) Fact("Invånare", if (c.pop > 0) fmtPop(c.pop) + (if (c.popYear > 0) " (${c.popYear})" else "") else "–")
        if (c.area > 0) Fact("Yta", "${Geo.formatArea(c.area)} km²")
        // Officiella språk (namn som telefonen inte känner till hoppas över), högst fem
        val langNames = c.langs.mapNotNull { code -> Geo.languageName(code).takeIf { it != code } }.distinct()
        if (langNames.isNotEmpty()) Fact("Språk",
            langNames.take(5).joinToString(", ") + if (langNames.size > 5) " m.fl." else "")
        if (c.cur.isNotBlank()) Fact("Valuta", Geo.currencyName(c.cur))
        if (c.isUnit) Fact("Del av", c.partOf)
        else Fact("Världsdel", if (c.region.isNotBlank() && c.region != c.cont) "${c.cont} · ${c.region}" else c.cont)
        val ns = c.neighbors.mapNotNull { d.unit(it) }
        if (ns.isNotEmpty()) {
            Text(if (c.isUnit) "GRÄNSAR TILL" else "GRANNLÄNDER", fontSize = 11.sp, letterSpacing = 1.4.sp, color = Palette.Pencil, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                ns.forEach { n ->
                    Text("${n.flag} ${n.sv}", Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.Foam).clickable { onCountry(n.iso) }
                        .padding(horizontal = 10.dp, vertical = 6.dp), color = Palette.Deep, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, color = Palette.Pencil, fontSize = 14.sp, modifier = Modifier.width(92.dp))
        Text(value, color = Palette.Deep, fontSize = 14.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticePanel(
    d: GeoData, p: GeoProgress, area: GeoArea2, members: List<GeoCountry>, homework: GeoHomework?, today: Long,
    onStart: (List<GeoDrill>) -> Unit, onHomework: () -> Unit, onMaxMode: (Boolean) -> Unit,
) {
    val now = System.currentTimeMillis()
    val drills = d.drillsFor(area.key)
    val hasCap = GeoDrill.CAPITAL in drills
    val known = members.count { c -> p.review(c.iso, GeoDrill.POINT)?.let { it.step >= 2 } == true }
    val capKnown = members.count { c -> p.review(c.iso, GeoDrill.CAPITAL)?.let { it.step >= 2 } == true }
    val due = members.sumOf { c -> GeoDrill.entries.count { dr -> p.review(c.iso, dr)?.let { it.dueAt <= now } == true } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(area.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Deep)
            Text(plural(members.firstOrNull(), members.size) + " · hittar $known" +
                (if (hasCap) " · ${members.firstOrNull()?.capLabel?.ifBlank { null }?.lowercase()?.let { if (it == "huvudstad") "huvudstäder" else "residensstäder" } ?: "huvudstäder"} $capKnown" else "") +
                if (due > 0) " · $due att repetera" else "",
                fontSize = 13.sp, color = Palette.Pencil)
        }
    }
    if (members.isNotEmpty()) LinearProgressIndicator(
        progress = { if (hasCap) (known + capKnown) / (2f * members.size) else known / members.size.toFloat() },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(CircleShape),
        color = Palette.Kan, trackColor = Palette.DeskDark,
    )
    if (homework != null) {
        val left = homework.testDay?.let { it - today }
        val tip = when {
            left == null -> "Öva lite varje dag – 10 minuter räcker."
            left < 0 -> "Förhöret har varit. Bra jobbat! Repetera ibland så sitter det kvar."
            left == 0L -> "Förhör i dag! Kör en snabb repetition."
            left == 1L -> "Förhör i morgon – kör ett generalprov med alla övningar."
            left <= 3 -> "Snart förhör: repetera det du är osäker på och stava huvudstäderna."
            else -> "Lär in några nya länder om dagen och repetera de gamla."
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.OsakerPaper).clickable(onClick = onHomework).padding(12.dp)) {
            Text("📅 Läxa" + (homework.testDay?.let { " – förhör ${fmtDay(it)}" } ?: ""), fontWeight = FontWeight.SemiBold, color = Palette.Deep)
            Text(tip, fontSize = 13.sp, color = Palette.Deep)
            Button(onClick = {
                val ds = if (left != null && left <= 1) drills.filter { it in homework.drills || it == GeoDrill.POINT } else homework.drills.filter { it in drills }
                onStart(ds.ifEmpty { listOf(GeoDrill.POINT) })
            }, colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean), modifier = Modifier.padding(top = 6.dp)) {
                Text(if (today in homework.doneDays) "Öva mer" else "Dagens pass")
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    Text("ÖVA", fontSize = 11.sp, letterSpacing = 1.4.sp, color = Palette.Pencil)
    // Maxläge: alla i området varje omgång (t.ex. alla Europas 46 länder)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(if (p.maxMode) Palette.Foam else Color.Transparent).clickable { onMaxMode(!p.maxMode) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🏔️", fontSize = 24.sp, modifier = Modifier.width(42.dp))
        Column(Modifier.weight(1f)) {
            Text("Maxläge", fontWeight = FontWeight.Medium, color = Palette.Deep)
            Text(
                if (p.maxMode) "Varje omgång: alla ${plural(members.firstOrNull(), members.size)} i ${area.title}"
                else "Öva på alla i ${area.title} på en gång i stället för några i taget",
                fontSize = 12.sp, color = Palette.Pencil,
            )
        }
        Switch(checked = p.maxMode, onCheckedChange = onMaxMode)
    }
    drills.forEach { dr ->
        val sample = members.firstOrNull()
        val title = drillTitle(dr, sample)
        val sub = if (sample?.isUnit == true) when (dr) {
            GeoDrill.POINT -> "Hitta det på blindkartan"
            GeoDrill.CAPITAL -> "Stava ${capWord(sample)}"
            GeoDrill.CAPITAL_COUNTRY -> "Peka på ${definite(sample)} som har den"
            GeoDrill.NEIGHBORS -> "Peka ut alla som gränsar till det"
            else -> dr.sub
        } else dr.sub
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onStart(listOf(dr)) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(dr.icon, fontSize = 24.sp, modifier = Modifier.width(42.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, color = Palette.Deep)
                Text(sub, fontSize = 12.sp, color = Palette.Pencil)
            }
            val n = members.count { c -> p.review(c.iso, dr)?.let { it.dueAt <= now } == true }
            if (n > 0) Text("$n", Modifier.clip(CircleShape).background(Palette.OsakerPaper).padding(horizontal = 8.dp, vertical = 2.dp), color = Palette.Osaker, fontSize = 13.sp)
        }
    }
    if (homework == null) OutlinedButton(onClick = onHomework, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text("📅 Gör ${area.title} till veckans läxa")
    }
    Text("Tips: tryck på ett land för faktaruta och uttal. Nyp för att zooma, dra för att snurra.",
        fontSize = 12.sp, color = Palette.Pencil, modifier = Modifier.padding(top = 8.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayerSheet(p: GeoProgress, repo: Repository, onDismiss: () -> Unit) {
    val l = p.layers
    fun set(f: (GeoLayerPrefs) -> GeoLayerPrefs) = repo.updateGeo { it.copy(layers = f(it.layers)) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Paper) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Kartlager", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            LayerRow("🏷️", "Landnamn", l.names) { v -> set { it.copy(names = v) } }
            LayerRow("🏛️", "Huvudstäder", l.capitals) { v -> set { it.copy(capitals = v) } }
            LayerRow("🏙️", "De tre största städerna", l.cities) { v -> set { it.copy(cities = v) } }
            LayerRow("🚩", "Flaggor", l.flags) { v -> set { it.copy(flags = v) } }
            LayerRow("〰️", "Floder och älvar", l.rivers) { v -> set { it.copy(rivers = v) } }
            LayerRow("💧", "Sjöar", l.lakes) { v -> set { it.copy(lakes = v) } }
            LayerRow("⛰️", "Berg och bergskedjor", l.mountains) { v -> set { it.copy(mountains = v) } }
            LayerRow("🟩", "Visa hur bra jag kan länderna", l.progress) { v -> set { it.copy(progress = v) } }
            LayerRow("🏝️", "Ta med områden som inte är självständiga länder", p.includeTerritories) { v -> repo.updateGeo { it.copy(includeTerritories = v) } }
        }
    }
}

@Composable
private fun LayerRow(icon: String, title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 22.sp, modifier = Modifier.width(40.dp))
        Text(title, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

/** Alla områden man kan göra läxa på: världen, världsdelar, regioner, landskap, län, hav, delstater … */
fun GeoData.allAreas(): List<GeoArea2> = buildList {
    add(Geo.WORLD)
    areas.forEach { (c, regions) ->
        add(c)
        regions.forEach { add(it.copy(title = "${c.title} · ${it.title}")) }
        if (c.key == "Europa") subset("eu-seas")?.let { add(area("set:eu-seas")) }
    }
    subsets.filter { !it.info.water }.forEach { set ->
        add(area("set:${set.key}"))
        set.info.regions.forEach { r -> add(area("set:${set.key}/$r")) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeworkDialog(
    d: GeoData, initialArea: String, existing: GeoHomework?,
    onDismiss: () -> Unit, onSave: (GeoHomework) -> Unit, onDelete: (GeoHomework) -> Unit,
) {
    var areaKey by remember { mutableStateOf(existing?.area ?: initialArea) }
    val area = remember(areaKey) { d.area(areaKey) }
    val available = remember(areaKey) { d.drillsFor(areaKey) }
    var title by remember { mutableStateOf(existing?.title ?: area.title) }
    var titleEdited by remember { mutableStateOf(existing != null && existing.title != d.area(existing.area).title) }
    var testDay by remember { mutableStateOf<Long?>(existing?.testDay ?: (Scheduler.today() + 4)) }
    var drills by remember { mutableStateOf(existing?.drills?.toSet() ?: setOf(GeoDrill.POINT, GeoDrill.CAPITAL)) }
    var picking by remember { mutableStateOf(false) }
    var areaMenu by remember { mutableStateOf(false) }
    val chosen = available.filter { it in drills }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Ny läxa" else "Redigera läxa") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Område", color = Palette.Pencil, fontSize = 13.sp)
                Box {
                    OutlinedButton(onClick = { areaMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("${area.title}  ▾") }
                    androidx.compose.material3.DropdownMenu(expanded = areaMenu, onDismissRequest = { areaMenu = false },
                        modifier = Modifier.heightIn(max = 420.dp)) {
                        d.allAreas().forEach { a ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(a.title, fontWeight = if (a.key == areaKey) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    areaKey = a.key; areaMenu = false
                                    if (!titleEdited) title = a.title
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = title, onValueChange = { title = it; titleEdited = true }, singleLine = true,
                    label = { Text("Namn på läxan") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Förhörsdag", color = Palette.Pencil, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { picking = true }) { Text(testDay?.let { fmtDay(it) } ?: "Välj datum") }
                    if (testDay != null) TextButton(onClick = { testDay = null }) { Text("Inget förhör") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Vad ska kunnas?", color = Palette.Pencil, fontSize = 13.sp)
                available.forEach { dr ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                        drills = if (dr in drills) drills - dr else drills + dr
                    }) {
                        Checkbox(checked = dr in drills, onCheckedChange = { drills = if (it) drills + dr else drills - dr })
                        Text(drillTitle(dr, d.members(area, false).firstOrNull()))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = {
                onSave(GeoHomework(existing?.id ?: java.util.UUID.randomUUID().toString(), areaKey, title.trim().ifBlank { area.title }, testDay,
                    chosen, createdAt = existing?.createdAt ?: System.currentTimeMillis(), doneDays = existing?.doneDays ?: emptyMap()))
            }) { Text("Spara") }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onDelete(existing) }) { Text("Radera", color = Palette.KanInte) }
                TextButton(onClick = onDismiss) { Text("Avbryt") }
            }
        },
    )
    if (picking) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (testDay ?: (Scheduler.today() + 4)) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { testDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Avbryt") } },
        ) { DatePicker(st) }
    }
}

/** Alla geografiläxor: öva, redigera, radera eller skapa en ny. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeworkSheet(
    d: GeoData, p: GeoProgress, onDismiss: () -> Unit,
    onOpen: (GeoHomework) -> Unit, onEdit: (GeoHomework) -> Unit, onDelete: (GeoHomework) -> Unit, onNew: () -> Unit,
) {
    val today = Scheduler.today()
    // Kommande först (närmast förhör överst), sedan de utan datum, sist de som varit
    val list = p.homework.sortedWith(compareBy<GeoHomework>(
        { (it.testDay ?: Long.MAX_VALUE) < today },
        { it.testDay ?: Long.MAX_VALUE },
    ))
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Paper) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Text("Läxor i geografi", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Palette.Deep)
            if (list.isEmpty()) Text("Inga läxor än. Skapa en med knappen nedan.", color = Palette.Pencil, modifier = Modifier.padding(vertical = 10.dp))
            list.forEach { hw ->
                val past = (hw.testDay ?: Long.MAX_VALUE) < today
                Column(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (past) Palette.Desk else Palette.OsakerPaper).clickable { onOpen(hw) }.padding(12.dp)
                ) {
                    Text(hw.title, fontWeight = FontWeight.SemiBold, color = Palette.Deep)
                    val areaTitle = d.area(hw.area).title
                    Text(
                        listOfNotNull(
                            areaTitle.takeIf { it != hw.title },
                            hw.testDay?.let { (if (past) "förhör var " else "förhör ") + fmtDay(it) } ?: "inget förhörsdatum",
                        ).joinToString(" · "),
                        fontSize = 13.sp, color = Palette.Pencil,
                    )
                    Text(hw.drills.joinToString(", ") { drillTitle(it, d.members(d.area(hw.area), false).firstOrNull()) },
                        fontSize = 12.sp, color = Palette.Pencil)
                    Row {
                        TextButton(onClick = { onOpen(hw) }) { Text("Öva") }
                        TextButton(onClick = { onEdit(hw) }) { Text("Redigera") }
                        TextButton(onClick = { onDelete(hw) }) { Text("Radera", color = Palette.KanInte) }
                    }
                }
            }
            Button(onClick = onNew, colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) { Text("➕ Ny läxa") }
        }
    }
}

/** Själva övningen: frågekort överst, kartan i mitten, svar och rättning längst ner. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrillScreen(
    d: GeoData, p: GeoProgress, s: Session, globe: GlobeState, area: GeoArea2, memberSet: Set<String>, overlay: MapUnits?,
    repo: Repository, speaker: Speaker, onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val item = s.current
    if (item == null) {
        SessionSummary(s, d, repo, onClose)
        return
    }
    if (item.drill == GeoDrill.DRAG_FLAGS) {
        androidx.compose.runtime.key(s.index) { DragFlagsRound(d, p, s, globe, area, memberSet, repo, speaker, onClose) }
        return
    }
    // Varje fråga får en egen komposition: då kan inga tryck- eller knappfunktioner från förra frågan leva kvar
    val view = remember { mutableStateOf("") }
    androidx.compose.runtime.key(s.index) { DrillQuestion(d, p, s, item, globe, area, memberSet, overlay, view, repo, speaker, onClose) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrillQuestion(
    d: GeoData, p: GeoProgress, s: Session, item: DrillItem, globe: GlobeState, area: GeoArea2, memberSet: Set<String>,
    overlay: MapUnits?, viewState: androidx.compose.runtime.MutableState<String>,
    repo: Repository, speaker: Speaker, onClose: () -> Unit,
) {
    val c = d.unit(item.iso)!!
    // Svarsläge per fråga
    var answered by remember(s.index) { mutableStateOf<Grade?>(null) }
    var tries by remember(s.index) { mutableIntStateOf(0) }
    var wrongTaps by remember(s.index) { mutableStateOf(listOf<String>()) }
    var found by remember(s.index) { mutableStateOf(setOf<String>()) }
    var typed by remember(s.index) { mutableStateOf("") }
    var message by remember(s.index) { mutableStateOf("") }
    val neighbors = remember(item) { c.neighbors.filter { d.unit(it) != null } }

    fun finish(g: Grade) {
        if (answered != null) return
        answered = g
        val old = p.review(item.iso, item.drill) ?: Review()
        val next = Scheduler.grade(old, g, testDay = s.testDay)
        repo.updateGeo { it.copy(reviews = it.reviews + ("${item.iso}:${item.drill.name}" to next)) }
        s.results.add(item to g)
        if (g == Grade.KAN_INTE && !item.retry) {
            // Kommer tillbaka om några frågor
            val at = minOf(s.index + 4, s.items.size)
            s.items.add(at, DrillItem(item.iso, item.drill, retry = true))
        }
        val capitalAsked = item.drill == GeoDrill.CAPITAL || item.drill == GeoDrill.CAPITAL_COUNTRY
        speaker.speakTag(
            if (capitalAsked) c.capital?.let { it.local.ifBlank { it.sv } } ?: c.local else c.local.ifBlank { c.sv },
            c.localeTag(),
            fallbackText = if (capitalAsked) c.capital?.sv ?: c.sv else c.sv,
        )
    }

    fun onMapTap(iso: String?) {
        if (answered != null || iso == null) return
        // Landskap, län, delstater och hav: tryck på grannländer (t.ex. Norge) räknas inte som fel
        if (c.isUnit && d.subsetOfUnit(iso) == null) { message = "Peka på ${if (c.noun == "hav") "ett hav eller en vik" else "ett ${c.noun}"} på kartan."; return }
        when (item.drill) {
            GeoDrill.POINT, GeoDrill.CAPITAL_COUNTRY, GeoDrill.FLAG -> {
                if (iso == item.iso) { finish(if (tries == 0) Grade.KAN else Grade.OSAKER); message = "Rätt! ✓" }
                else {
                    tries++
                    wrongTaps = wrongTaps + iso
                    val name = d.unit(iso)?.sv ?: ""
                    if (tries >= 2) { finish(Grade.KAN_INTE); message = "Det där är $name. Rätt svar är markerat i grönt." }
                    else message = "Det där är $name. Försök igen!"
                }
            }
            GeoDrill.NEIGHBORS -> {
                if (iso == item.iso) return
                if (iso in neighbors) {
                    found = found + iso
                    message = "✓ ${d.unit(iso)?.sv}"
                    if (found.size == neighbors.size) {
                        finish(when (wrongTaps.size) { 0 -> Grade.KAN; 1, 2 -> Grade.OSAKER; else -> Grade.KAN_INTE })
                        message = "Alla ${neighbors.size} grannar hittade!"
                    }
                } else if (iso !in wrongTaps) {
                    wrongTaps = wrongTaps + iso
                    message = "${d.unit(iso)?.sv} gränsar inte till ${c.sv}."
                    if (wrongTaps.size >= 3) { finish(Grade.KAN_INTE); message = "Här är alla grannar till ${c.sv}." }
                }
            }
            else -> {}
        }
    }

    val highlight = buildMap {
        wrongTaps.forEach { put(it, C_WRONG) }
        when (item.drill) {
            GeoDrill.CAPITAL -> put(item.iso, C_TARGET)
            GeoDrill.NEIGHBORS -> {
                put(item.iso, C_TARGET)
                found.forEach { put(it, C_RIGHT) }
                if (answered != null) neighbors.forEach { if (it !in found) put(it, C_UNSURE) }
            }
            else -> if (answered != null) put(item.iso, C_RIGHT)
        }
    }
    val style = MapStyle(
        layers = MapLayers(names = false, capitals = false),
        focus = { it in memberSet || area.key == Geo.WORLD.key || it in neighbors },
        focusAll = area.key == Geo.WORLD.key,
        highlight = highlight,
        blind = answered == null,
        marker = if (item.drill == GeoDrill.CAPITAL && answered != null) c.capital?.let { it.lat to it.lon } else null,
    )

    // Kartans utsnitt: landet vid huvudstads- och grannfrågor, annars området. Efter svaret zoomas små länder fram.
    var view by viewState
    LaunchedEffect(s.index, answered) {
        fun around(factor: Double, min: Double) = GeoArea2("${c.iso}/$factor", c.sv, c.lx, c.ly,
            maxOf(min, kotlin.math.sqrt(c.area) / 111.0 * factor).coerceAtMost(90.0),
            maxOf(min, kotlin.math.sqrt(c.area) / 111.0 * factor).coerceAtMost(90.0) * 0.7) { true }
        val target = when {
            item.drill == GeoDrill.NEIGHBORS -> around(4.0, if (c.isUnit) 6.0 else 16.0)
            item.drill == GeoDrill.CAPITAL -> around(3.0, if (c.isUnit) 5.0 else 10.0)
            answered != null && c.area < 60_000 -> around(4.0, 5.0)
            else -> area
        }
        if (target.key != view) { view = target.key; globe.animateTo(target) }
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).imePadding()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Avsluta", tint = Palette.Deep) }
            LinearProgressIndicator(
                progress = { s.index / s.items.size.toFloat() },
                modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape), color = Palette.Ocean, trackColor = Palette.DeskDark,
            )
            Text("  ${s.index + 1}/${s.items.size}  ", color = Palette.Pencil)
        }
        // Frågan
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Paper).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(drillTitle(item.drill, c).uppercase(), fontSize = 11.sp, letterSpacing = 1.4.sp, color = Palette.Pencil)
            when (item.drill) {
                GeoDrill.POINT -> Text("Var ligger ${c.sv}?", fontFamily = Hand, fontSize = 30.sp, color = Palette.Deep)
                GeoDrill.CAPITAL -> Text("Vad heter ${capWord(c)} i ${c.sv}?", fontFamily = Hand, fontSize = 28.sp, color = Palette.Deep)
                GeoDrill.CAPITAL_COUNTRY -> Text(
                    if (c.isUnit) "Vilket ${c.noun} har ${capWord(c)} ${c.capital?.sv}?".replace("Vilket delstat", "Vilken delstat").replace("Vilket provins", "Vilken provins")
                    else "Vilket land har huvudstaden ${c.capital?.sv}?", fontFamily = Hand, fontSize = 28.sp, color = Palette.Deep)
                GeoDrill.FLAG -> { Text(c.flag, fontSize = 64.sp); Text("Peka på landet med den här flaggan", color = Palette.Deep) }
                GeoDrill.NEIGHBORS -> Text((if (c.isUnit) "Peka ut grannarna till" else "Peka ut grannländerna till") + " ${c.sv} (${found.size}/${neighbors.size})", fontFamily = Hand, fontSize = 26.sp, color = Palette.Deep)
                GeoDrill.DRAG_FLAGS -> {}
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            GlobeMap(globe, d, style, Modifier.fillMaxSize(), overlay = overlay, onTap = ::onMapTap)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Palette.Paper)
                .navigationBarsPadding().heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            if (item.drill == GeoDrill.CAPITAL && answered == null) {
                fun check() {
                    if (typed.isBlank()) return
                    val cap = c.capital ?: return
                    val r = AnswerCheck.check(typed, cap.sv, cap.alts + listOfNotNull(cap.local.ifBlank { null }), "swe")
                    finish(r.grade)
                    message = when (r.grade) {
                        Grade.KAN -> "Rätt! ✓"
                        Grade.OSAKER -> "Nästan – rätt stavning: ${cap.sv}"
                        Grade.KAN_INTE -> "Rätt svar: ${cap.sv}"
                    }
                }
                OutlinedTextField(
                    value = typed, onValueChange = { typed = it }, singleLine = true, label = { Text(c.capLabel.ifBlank { "Huvudstad" }) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { check() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { check() }, enabled = typed.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean)) { Text("Rätta") }
                    TextButton(onClick = { typed = ""; finish(Grade.KAN_INTE); message = "Rätt svar: ${c.capital?.sv}" }) { Text("Vet inte") }
                }
            } else if (answered == null) {
                Text(message.ifBlank { "Tryck på kartan. Nyp för att zooma." }, color = if (wrongTaps.isEmpty()) Palette.Pencil else Palette.KanInte)
                if (item.drill == GeoDrill.NEIGHBORS) TextButton(onClick = { finish(Grade.KAN_INTE); message = "Här är alla grannar till ${c.sv}." }) { Text("Visa svaret") }
                else TextButton(onClick = { finish(Grade.KAN_INTE); message = "Här ligger ${c.sv}." }) { Text("Vet inte") }
            }
            if (answered != null) {
                val col = when (answered) { Grade.KAN -> Palette.Kan; Grade.OSAKER -> Palette.Osaker; else -> Palette.KanInte }
                Text(message, color = col, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                if (item.drill == GeoDrill.CAPITAL && typed.isNotBlank() && answered != Grade.KAN) Text("Du skrev: $typed", color = Palette.Pencil, fontSize = 13.sp)
                Button(
                    onClick = { s.index++ },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) { Text(if (s.index + 1 < s.items.size) "Nästa" else "Klar") }
                FactCard(d, c, speaker)
            }
        }
    }
}

@Composable
private fun SessionSummary(s: Session, d: GeoData, repo: Repository, onClose: () -> Unit) {
    LaunchedEffect(Unit) {
        val today = Scheduler.today()
        repo.update { a ->
            a.copy(practiceDays = a.practiceDays + today, geo = a.geo.copy(homework = a.geo.homework.map {
                if (it.id == s.homeworkId) it.copy(doneDays = it.doneDays + (today to "geo")) else it
            }))
        }
    }
    // Första svaret per fråga räknas
    val last = s.results.groupBy { it.first.iso + it.first.drill }.mapValues { it.value.first().second }
    val kan = last.values.count { it == Grade.KAN }
    val osaker = last.values.count { it == Grade.OSAKER }
    val inte = last.values.count { it == Grade.KAN_INTE }
    val missed = s.results.filter { it.second != Grade.KAN }.map { it.first.iso }.distinct().mapNotNull { d.unit(it) }
    Column(
        Modifier.fillMaxSize().background(Palette.Desk).statusBarsPadding().navigationBarsPadding().padding(20.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🐬", fontSize = 64.sp, modifier = Modifier.padding(top = 30.dp))
        Text("Bra jobbat!", fontFamily = Hand, fontSize = 40.sp, color = Palette.Deep)
        Text(s.title, color = Palette.Pencil)
        if (last.isNotEmpty()) Text("$kan av ${last.size} rätt på första försöket", color = Palette.Deep, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pile("Kan", kan, Palette.Kan, Palette.KanPaper)
            Pile("Osäker", osaker, Palette.Osaker, Palette.OsakerPaper)
            Pile("Kan inte", inte, Palette.KanInte, Palette.KanIntePaper)
        }
        if (missed.isNotEmpty()) {
            Text("Öva extra på", Modifier.padding(top = 18.dp), color = Palette.Pencil)
            missed.forEach { c -> Text("${c.flag} ${c.sv} – ${c.capital?.sv ?: ""}", color = Palette.Deep, modifier = Modifier.padding(2.dp)) }
            Text("De du inte kunde kommer tillbaka om 10 minuter – då fastnar de bättre.", fontSize = 13.sp, color = Palette.Pencil, modifier = Modifier.padding(top = 6.dp))
        }
        Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean), modifier = Modifier.padding(top = 24.dp).fillMaxWidth()) {
            Text("Tillbaka till kartan")
        }
    }
}

@Composable
private fun Pile(title: String, n: Int, ink: Color, paper: Color) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(paper).padding(horizontal = 18.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = ink)
        Text(title, color = ink, fontSize = 13.sp)
    }
}

/**
 * Dra flaggorna: upp till sex flaggor ligger i en bricka under kartan. Dra varje flagga till sitt land.
 * Rätt -> flaggan fastnar på landet. Fel -> flaggan studsar tillbaka och landet blinkar rosa.
 * Två fel på samma flagga -> rätt land visas. Betyg per land: rätt direkt = Kan, efter ett fel = Osäker, annars Kan inte.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DragFlagsRound(
    d: GeoData, p: GeoProgress, s: Session, globe: GlobeState, area: GeoArea2, memberSet: Set<String>,
    repo: Repository, speaker: Speaker, onClose: () -> Unit,
) {
    val batch = remember(s.index) {
        s.items.drop(s.index).takeWhile { it.drill == GeoDrill.DRAG_FLAGS }.take(6)
    }
    val countries = remember(batch) { batch.mapNotNull { d.unit(it.iso) } }
    val mistakes = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    val placed = remember { mutableStateListOf<String>() }
    val revealed = remember { mutableStateListOf<String>() }
    var flash by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("Dra flaggorna till rätt land. Nyp för att zooma.") }
    // Dragning: vilken flagga och var fingret är (i skärmens koordinater)
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var mapOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rootOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val done = placed.size + revealed.size == countries.size
    // Flaggan visas en bit ovanför fingret så att man ser var den hamnar
    val liftPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
    val halfFlagPx = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.toPx() }

    fun grade(c: GeoCountry, g: Grade) {
        val old = p.review(c.iso, GeoDrill.DRAG_FLAGS) ?: Review()
        val next = Scheduler.grade(old, g, testDay = s.testDay)
        repo.updateGeo { it.copy(reviews = it.reviews + ("${c.iso}:${GeoDrill.DRAG_FLAGS.name}" to next)) }
        s.results.add(DrillItem(c.iso, GeoDrill.DRAG_FLAGS) to g)
    }

    fun drop(c: GeoCountry, rootPos: androidx.compose.ui.geometry.Offset) {
        val local = rootPos - mapOrigin
        if (local.x < 0 || local.y < 0 || local.x > globe.width || local.y > globe.height) return
        val hit = globe.hit?.invoke(local) ?: run { message = "Släpp flaggan på ett land."; return }
        if (hit == c.iso) {
            placed.add(c.iso)
            grade(c, when (mistakes[c.iso] ?: 0) { 0 -> Grade.KAN; 1 -> Grade.OSAKER; else -> Grade.KAN_INTE })
            message = "Rätt! ${c.flag} ${c.sv}"
            speaker.speakTag(c.local.ifBlank { c.sv }, c.localeTag(), fallbackText = c.sv)
        } else {
            val n = (mistakes[c.iso] ?: 0) + 1
            mistakes[c.iso] = n
            flash = hit
            val name = d.unit(hit)?.sv ?: ""
            if (n >= 2) {
                revealed.add(c.iso)
                grade(c, Grade.KAN_INTE)
                message = "Det där är $name. ${c.flag} hör till ${c.sv} – markerat i gult."
            } else message = "Det där är $name. Försök igen!"
        }
    }

    LaunchedEffect(flash) { if (flash != null) { delay(900); flash = null } }
    LaunchedEffect(Unit) { if (area.key != Geo.WORLD.key || globe.flat < 0.5f) globe.animateTo(area) }

    val style = MapStyle(
        layers = MapLayers(names = false, capitals = false),
        focus = { it in memberSet || area.key == Geo.WORLD.key },
        focusAll = area.key == Geo.WORLD.key,
        highlight = buildMap {
            placed.forEach { put(it, C_RIGHT) }
            revealed.forEach { put(it, C_UNSURE) }
            flash?.let { put(it, C_WRONG) }
        },
        blind = true,
        flagsOn = (placed + revealed).toSet(),
    )

    Box(Modifier.fillMaxSize().background(Palette.Desk).onGloballyPositioned { rootOrigin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Avsluta", tint = Palette.Deep) }
                LinearProgressIndicator(
                    progress = { (s.index + placed.size + revealed.size) / s.items.size.toFloat() },
                    modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape), color = Palette.Ocean, trackColor = Palette.DeskDark,
                )
                Text("  ${placed.size + revealed.size}/${countries.size}  ", color = Palette.Pencil)
            }
            Text("Dra flaggorna till rätt land", fontFamily = Hand, fontSize = 28.sp, color = Palette.Deep,
                modifier = Modifier.padding(horizontal = 16.dp))
            Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { mapOrigin = it.positionInRoot() }) {
                GlobeMap(globe, d, style, Modifier.fillMaxSize())
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Palette.Paper)
                    .navigationBarsPadding().padding(16.dp)
            ) {
                Text(message, color = if (flash != null) Palette.KanInte else Palette.Deep, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                if (!done) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        countries.filter { it.iso !in placed && it.iso !in revealed }.forEach { c ->
                            var origin by remember(c.iso) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                            val isDragged = dragging == c.iso
                            Box(
                                Modifier.size(64.dp).clip(RoundedCornerShape(14.dp))
                                    .background(if (isDragged) Palette.Foam else Palette.Desk)
                                    .onGloballyPositioned { origin = it.positionInRoot() }
                                    .pointerInput(c.iso) {
                                        detectDragGestures(
                                            onDragStart = { o -> dragging = c.iso; dragPos = origin + o },
                                            onDrag = { change, amount -> change.consume(); dragPos += amount },
                                            onDragEnd = { drop(c, dragPos - androidx.compose.ui.geometry.Offset(0f, liftPx)); dragging = null },
                                            onDragCancel = { dragging = null },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) { if (!isDragged) Text(c.flag, fontSize = 38.sp) }
                        }
                    }
                    Text("Tips: håll fingret på flaggan och dra den till landet.", fontSize = 12.sp, color = Palette.Pencil,
                        modifier = Modifier.padding(top = 8.dp))
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        countries.forEach { c ->
                            val ok = c.iso in placed && (mistakes[c.iso] ?: 0) == 0
                            Text("${c.flag} ${c.sv}", Modifier.clip(RoundedCornerShape(10.dp))
                                .background(if (ok) Palette.KanPaper else if (c.iso in placed) Palette.OsakerPaper else Palette.KanIntePaper)
                                .clickable { speaker.speakTag(c.local.ifBlank { c.sv }, c.localeTag(), fallbackText = c.sv) }
                                .padding(horizontal = 10.dp, vertical = 6.dp), color = Palette.Deep)
                        }
                    }
                    Button(
                        onClick = { s.index += batch.size },
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    ) { Text(if (s.index + batch.size < s.items.size) "Nästa omgång" else "Klar") }
                }
            }
        }
        // Flaggan som följer fingret
        dragging?.let { iso ->
            val c = d.unit(iso) ?: return@let
            val pos = dragPos - rootOrigin
            Box(Modifier.offset {
                androidx.compose.ui.unit.IntOffset((pos.x - halfFlagPx).toInt(), (pos.y - liftPx - halfFlagPx).toInt())
            }.size(56.dp), contentAlignment = Alignment.Center) { Text(c.flag, fontSize = 44.sp) }
        }
    }
}
