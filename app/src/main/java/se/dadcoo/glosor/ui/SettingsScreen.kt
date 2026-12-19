package se.dadcoo.glosor.ui

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.reminders.Reminders
import java.time.LocalDate

@Composable
fun SettingsScreen(speaker: se.dadcoo.glosor.audio.Speaker, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val data by repo.state.collectAsState()
    val s = data.settings
    var canNotify by remember { mutableStateOf(Reminders.canNotify(ctx)) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = Reminders.canNotify(ctx); Reminders.scheduleDaily(ctx)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(repo.exportJson().toByteArray()) }
            Toast.makeText(ctx, "Säkerhetskopian är sparad", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { Toast.makeText(ctx, "Kunde inte spara: ${e.message}", Toast.LENGTH_LONG).show() }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = try {
            ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        } catch (e: Exception) { null }
    }

    fun setTimes(times: List<Int>) { repo.updateSettings { it.copy(reminderTimes = times.distinct().sorted()) }; Reminders.scheduleDaily(ctx) }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Tillbaka") }
            Text("Inställningar", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PaperCard(Modifier.fillMaxWidth(), seed = 11, elevation = 3.dp, ruled = false) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Påminnelser", fontWeight = FontWeight.SemiBold)
                            Text("Bara när det finns något att träna", fontSize = 13.sp, color = Palette.Pencil)
                        }
                        Switch(s.remindersOn, { on ->
                            repo.updateSettings { it.copy(remindersOn = on) }; Reminders.scheduleDaily(ctx)
                            if (on && Build.VERSION.SDK_INT >= 33 && !canNotify) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Ocean))
                    }
                    if (s.remindersOn) {
                        Text("Två korta pass om dagen fungerar bäst – t.ex. efter skolan och på kvällen.", fontSize = 13.sp, color = Palette.Pencil)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.reminderTimes.forEach { m ->
                                InputChip(selected = false, onClick = { setTimes(s.reminderTimes - m) },
                                    label = { Text("%02d:%02d  ✕".format(m / 60, m % 60)) })
                            }
                            if (s.reminderTimes.size < 4) AssistChip(onClick = {
                                TimePickerDialog(ctx, { _, h, min -> setTimes(s.reminderTimes + (h * 60 + min)) }, 17, 0, true).show()
                            }, label = { Text("+ Tid") })
                        }
                        if (!canNotify) {
                            Text("Notiser är avstängda för appen.", color = Palette.KanInte, fontSize = 13.sp)
                            if (Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick = { perm.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Tillåt notiser")
                            }
                        }
                    }
                }
            }

            PaperCard(Modifier.fillMaxWidth(), seed = 12, elevation = 3.dp, ruled = false) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Läs upp orden automatiskt", fontWeight = FontWeight.SemiBold)
                            Text("Använder telefonens egen talsyntes, offline", fontSize = 13.sp, color = Palette.Pencil)
                        }
                        Switch(s.autoSpeak, { on -> repo.updateSettings { it.copy(autoSpeak = on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Ocean))
                    }
                    Text("Nya ord per pass: ${s.newPerSession}", fontWeight = FontWeight.SemiBold)
                    Slider(value = s.newPerSession.toFloat(), onValueChange = { v -> repo.updateSettings { it.copy(newPerSession = v.toInt()) } },
                        valueRange = 3f..20f, steps = 16)
                    Text("Max kort per pass: ${s.maxCardsPerSession}", fontWeight = FontWeight.SemiBold)
                    Slider(value = s.maxCardsPerSession.toFloat(), onValueChange = { v -> repo.updateSettings { it.copy(maxCardsPerSession = v.toInt()) } },
                        valueRange = 10f..60f, steps = 9)
                }
            }

            PaperCard(Modifier.fillMaxWidth(), seed = 14, elevation = 3.dp, ruled = false) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Träningssätt", fontWeight = FontWeight.SemiBold)
                    ToggleRow("Djupförståelse", "Förklaring och mening på korten, lucktexter i passen och fliken Djupförståelse",
                        s.deepMode) { on -> repo.updateSettings { it.copy(deepMode = on) } }
                    ToggleRow("Synonymläge", "Visar och tränar synonymer, godtar synonymer när man skriver (inte i glosförhör)",
                        s.synonymMode) { on -> repo.updateSettings { it.copy(synonymMode = on) } }
                    ToggleRow("Stavningsläge", "Skriv svaret på kortet innan det vänds – rättas bokstav för bokstav. Hörövningen blir diktamen.",
                        s.spellingMode) { on -> repo.updateSettings { it.copy(spellingMode = on) } }
                    ToggleRow("Uttalsträning", "Lyssna, säg ordet och jämför – med taligenkänning om telefonen har den offline",
                        s.pronunciation) { on -> repo.updateSettings { it.copy(pronunciation = on) } }
                }
            }

            PaperCard(Modifier.fillMaxWidth(), seed = 15, elevation = 3.dp, ruled = false) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Röster för uttal", fontWeight = FontWeight.SemiBold)
                    se.dadcoo.glosor.data.LANGS.forEach { (code, name) ->
                        val v = speaker.hasVoice(code)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, modifier = Modifier.weight(1f))
                            Text(when (v) { true -> "✅ finns"; false -> "❌ saknas"; null -> "…" },
                                color = if (v == false) Palette.KanInte else Palette.Pencil, fontSize = 14.sp)
                            TextButton(onClick = { speaker.speak(when (code) { "eng" -> "adventure"; "deu" -> "Abenteuer"; "fra" -> "aventure"; else -> "aventura" }, code) }) { Text("Testa") }
                        }
                    }
                    Text("Saknas en röst: på vanlig Android (t.ex. Pixel) finns Googles talsyntes – tryck Installera röst och ladda ner språket, sedan fungerar det offline. På GrapheneOS fungerar t.ex. RHVoice.",
                        fontSize = 12.sp, color = Palette.Pencil)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            try { ctx.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (e: Exception) { Toast.makeText(ctx, "Hittade inte röstinställningarna", Toast.LENGTH_SHORT).show() }
                        }) { Text("Röstinställningar") }
                        OutlinedButton(onClick = {
                            try { ctx.startActivity(android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (e: Exception) { Toast.makeText(ctx, "Ingen talsyntes installerad", Toast.LENGTH_SHORT).show() }
                        }) { Text("Installera röst") }
                    }
                }
            }

            PaperCard(Modifier.fillMaxWidth(), seed = 13, elevation = 3.dp, ruled = false) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Säkerhetskopia", fontWeight = FontWeight.SemiBold)
                    Text("All data finns bara på telefonen. Spara en kopia om du byter telefon.", fontSize = 13.sp, color = Palette.Pencil)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { export.launch("glosor-${LocalDate.now()}.json") }) { Text("Exportera") }
                        OutlinedButton(onClick = { restore.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Återställ") }
                    }
                }
            }

            Text("Delfinplugg fungerar helt utan nätverk – appen saknar internetbehörighet. Textigenkänning sker med Tesseract direkt på telefonen. Förklaringar och synonymer kommer från WordNet 3.0 (Princeton University). Svensk–engelsk ordbok: Folkets lexikon (KTH, CC BY-SA 2.5). Franska: WOLF/Open Multilingual Wordnet och Lefff. Allt är inbyggt i appen.",
                fontSize = 12.sp, color = Palette.Pencil)
            Spacer(Modifier.height(30.dp))
        }
    }

    pendingRestore?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Återställa säkerhetskopian?") },
            text = { Text("Allt som finns i appen nu ersätts med innehållet i filen.") },
            confirmButton = {
                TextButton(onClick = {
                    try { repo.importJson(text); Toast.makeText(ctx, "Återställd", Toast.LENGTH_SHORT).show() }
                    catch (e: Exception) { Toast.makeText(ctx, "Filen kunde inte läsas", Toast.LENGTH_LONG).show() }
                    pendingRestore = null
                }) { Text("Återställ") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Avbryt") } },
        )
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(sub, fontSize = 12.sp, color = Palette.Pencil)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Ocean))
    }
}
