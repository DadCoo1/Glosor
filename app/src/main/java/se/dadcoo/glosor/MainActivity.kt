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
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        handleShare(intent)
        setContent { GlosorTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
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

    @Composable
    private fun App() {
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
                        ?: se.dadcoo.glosor.data.Repository.get(this).state.value.decks.filter { !it.archived }.map { it.id }
                    screen = Screen.Study(p.kind, ids)
                },
                onOpenDeck = { screen = Screen.Deck(it) },
                onImport = { uris, text -> screen = Screen.Import(uris, text) },
                onManual = { screen = Screen.Import(emptyList(), null, manual = true) },
                onSettings = { screen = Screen.Settings },
            )
            Screen.Settings -> SettingsScreen(speaker, onBack = { screen = Screen.Home })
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
