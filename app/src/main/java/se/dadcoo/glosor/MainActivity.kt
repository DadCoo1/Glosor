package se.dadcoo.glosor

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.learn.Kind
import se.dadcoo.glosor.ui.DeckScreen
import se.dadcoo.glosor.ui.GlosorTheme
import se.dadcoo.glosor.ui.HomeScreen
import se.dadcoo.glosor.ui.ImportScreen
import se.dadcoo.glosor.ui.SettingsScreen
import se.dadcoo.glosor.ui.StudyScreen

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data class Lookup(val initial: String = "") : Screen
    data class GrammarHome(val lang: String = "swe") : Screen
    data object Geography : Screen
    data class Deck(val id: String) : Screen
    data class Import(val uris: List<Uri>, val text: String?, val deckId: String? = null, val manual: Boolean = false,
                      val token: Long = System.nanoTime()) : Screen
    data class Study(val kind: Kind, val deckIds: List<String>, val onlyWordIds: Set<String>? = null,
                     val back: Screen = Home, val token: Long = System.nanoTime()) : Screen
}

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)
    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        // Appen är alltid ljus: mörka ikoner i statusfältet även när telefonen har mörkt läge
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        handleShare(intent)
        setContent { GlosorTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onStop() {
        super.onStop()
        se.dadcoo.glosor.data.Repository.get(this).flush()
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }

    /** Ta emot en bild eller text som delas från en annan app (t.ex. skärmdump av läxan). */
    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type ?: return
        if (type.startsWith("image/")) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                            else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (uri != null) screen = Screen.Import(listOf(uri), null)
        } else if (type == "text/plain") {
            screen = Screen.Import(emptyList(), intent.getStringExtra(Intent.EXTRA_TEXT) ?: "")
        }
    }

    /** Visas i stället för appen efter en krasch, så att felet går att kopiera även om det sker vid start. */
    @Composable
    private fun CrashScreen(text: String, onContinue: () -> Unit) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.fillMaxSize().background(se.dadcoo.glosor.ui.Palette.Desk).systemBarsPadding().padding(20.dp)
                .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        ) {
            androidx.compose.material3.Text("Appen kraschade förra gången", fontSize = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            androidx.compose.material3.Text("Tryck Kopiera och klistra in felrapporten i chatten. Den innehåller inga glosor eller personuppgifter.",
                modifier = androidx.compose.ui.Modifier.padding(vertical = 10.dp))
            se.dadcoo.glosor.ui.BigButton("Kopiera felrapporten") {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                android.widget.Toast.makeText(this@MainActivity, "Kopierad", android.widget.Toast.LENGTH_SHORT).show()
            }
            androidx.compose.material3.TextButton(onClick = onContinue) { androidx.compose.material3.Text("Fortsätt till appen") }
            androidx.compose.foundation.text.selection.SelectionContainer {
                androidx.compose.material3.Text(text, fontSize = 11.sp, modifier = androidx.compose.ui.Modifier.padding(top = 10.dp))
            }
        }
    }

    @Composable
    private fun App() {
        var crash by androidx.compose.runtime.remember { mutableStateOf(CrashLog.pending(this)) }
        crash?.let { text ->
            CrashScreen(text) { CrashLog.clear(this); crash = null }
            return
        }
        val current = screen
        BackHandler(enabled = current != Screen.Home) {
            screen = when (current) {
                is Screen.Study -> current.back
                is Screen.Import -> current.deckId?.let { Screen.Deck(it) } ?: Screen.Home
                else -> Screen.Home
            }
        }
        when (current) {
            Screen.Home -> HomeScreen(
                onStart = { p ->
                    val ids = p.deck?.let { listOf(it.id) }
                        ?: se.dadcoo.glosor.data.Repository.get(this).state.value.decks
                            .filter { !it.archived && se.dadcoo.glosor.learn.Planner.kindFor(it) == Kind.REVIEW }.map { it.id }
                    screen = Screen.Study(p.kind, ids)
                },
                onOpenDeck = { screen = Screen.Deck(it) },
                onImport = { uris, text -> screen = Screen.Import(uris, text) },
                onManual = { screen = Screen.Import(emptyList(), null, manual = true) },
                onSettings = { screen = Screen.Settings },
                onLookup = { screen = Screen.Lookup() },
                onGrammar = { lang -> screen = Screen.GrammarHome(lang) },
                onGeo = { screen = Screen.Geography },
            )
            Screen.Settings -> SettingsScreen(speaker, onBack = { screen = Screen.Home })
            is Screen.Lookup -> se.dadcoo.glosor.ui.LookupScreen(speaker, current.initial, onBack = { screen = Screen.Home })
            Screen.Geography -> se.dadcoo.glosor.ui.geo.GeoScreen(speaker, onBack = { screen = Screen.Home })
            is Screen.GrammarHome -> se.dadcoo.glosor.ui.GrammarScreen(speaker, current.lang, onBack = { screen = Screen.Home })
            is Screen.Deck -> DeckScreen(
                deckId = current.id, speaker = speaker,
                onBack = { screen = Screen.Home },
                onStudy = { k -> screen = Screen.Study(k, listOf(current.id), back = current) },
                onAddMore = { screen = Screen.Import(emptyList(), null, deckId = current.id, manual = true) },
            )
            is Screen.Import -> androidx.compose.runtime.key(current.token) {
                ImportScreen(
                    uris = current.uris, initialText = current.text, existingDeckId = current.deckId, manual = current.manual,
                    onCancel = { screen = current.deckId?.let { Screen.Deck(it) } ?: Screen.Home },
                    onSaved = { id, learnNow ->
                        screen = if (learnNow) Screen.Study(Kind.LEARN, listOf(id), back = Screen.Deck(id)) else Screen.Deck(id)
                    },
                )
            }
            is Screen.Study -> androidx.compose.runtime.key(current.token) {
                StudyScreen(
                    kind = current.kind, deckIds = current.deckIds, onlyWordIds = current.onlyWordIds, speaker = speaker,
                    onClose = { screen = current.back },
                    onTrainWords = { deckId, ids -> screen = Screen.Study(Kind.ALL, listOf(deckId), ids, back = current.back) },
                )
            }
        }
    }
}
