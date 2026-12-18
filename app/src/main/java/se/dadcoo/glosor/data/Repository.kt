package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** All data i en enda JSON-fil i appens privata lagring. Inget lämnar telefonen. */
class Repository private constructor(private val file: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state

    private fun load(): AppData = try {
        if (file.exists()) json.decodeFromString(AppData.serializer(), file.readText()) else AppData()
    } catch (e: Exception) {
        // Behåll en kopia av en trasig fil i stället för att skriva över den
        file.copyTo(File(file.parentFile, "glosor-broken-${System.currentTimeMillis()}.json"), overwrite = true)
        AppData()
    }

    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val pending = java.util.concurrent.atomic.AtomicReference<AppData?>(null)

    /** Uppdaterar direkt i minnet; filen skrivs i bakgrunden (senaste versionen vinner). */
    @Synchronized
    fun update(block: (AppData) -> AppData) {
        val next = block(_state.value)
        _state.value = next
        if (pending.getAndSet(next) == null) writer.execute { writeLatest() }
    }

    private fun writeLatest() {
        val data = pending.getAndSet(null) ?: return
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(AppData.serializer(), data))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (e: Exception) {
            android.util.Log.e("Glosor", "Kunde inte spara", e)
        }
    }

    /** Vänta tills allt är sparat (anropas när appen lämnas). */
    fun flush() {
        try { writer.submit { writeLatest() }.get(3, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {}
    }

    fun deck(id: String): Deck? = _state.value.decks.firstOrNull { it.id == id }

    fun upsertDeck(deck: Deck) = update { d ->
        val list = d.decks.toMutableList()
        val i = list.indexOfFirst { it.id == deck.id }
        if (i >= 0) list[i] = deck else list.add(0, deck)
        d.copy(decks = list)
    }

    fun deleteDeck(id: String) = update { d -> d.copy(decks = d.decks.filterNot { it.id == id }) }

    fun updateWord(deckId: String, word: Word) = update { d ->
        d.copy(decks = d.decks.map { dk ->
            if (dk.id != deckId) dk else dk.copy(words = dk.words.map { if (it.id == word.id) word else it })
        })
    }

    fun markPracticed(deckIds: Collection<String>, kind: String, complete: Boolean = true) = update { d ->
        val today = LocalDate.now().toEpochDay()
        d.copy(
            practiceDays = d.practiceDays + today,
            decks = if (!complete) d.decks
                    else d.decks.map { dk -> if (dk.id in deckIds) dk.copy(doneDays = dk.doneDays + (today to kind)) else dk },
        )
    }

    fun exportJson(): String = Json { prettyPrint = true; encodeDefaults = true }.encodeToString(AppData.serializer(), _state.value)

    /** Ersätter all data med en säkerhetskopia. Kastar undantag om filen inte är giltig. */
    fun importJson(text: String) {
        val parsed = json.decodeFromString(AppData.serializer(), text)
        update { parsed }
    }

    fun updateGeo(block: (GeoProgress) -> GeoProgress) = update { it.copy(geo = block(it.geo)) }

    fun saveGrammarScore(topicId: String, percent: Int) = update { d ->
        val old = d.grammarScores[topicId] ?: GrammarScore()
        // Bara lyckade försök (minst 80 %) flyttar fram nästa repetition
        val attempts = if (percent >= 80) old.attempts + 1 else maxOf(1, old.attempts)
        d.copy(
            grammarScores = d.grammarScores + (topicId to GrammarScore(maxOf(old.best, percent), percent, System.currentTimeMillis(), attempts)),
            practiceDays = d.practiceDays + LocalDate.now().toEpochDay(),
        )
    }

        fun updateSettings(block: (Settings) -> Settings) = update { it.copy(settings = block(it.settings)) }

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(ctx: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(File(ctx.applicationContext.filesDir, "glosor.json")).also { instance = it }
        }
    }
}

fun streak(days: Set<Long>): Int {
    var day = LocalDate.now().toEpochDay()
    if (day !in days) day -= 1 // dagens pass kan vara ogjort än
    var n = 0
    while (day in days) { n++; day-- }
    return n
}
