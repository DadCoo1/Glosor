package se.dadcoo.glosor.data

import kotlinx.serialization.Serializable

/** Vilken hög kortet hamnade i efter ett försök. */
enum class Grade { KAN_INTE, OSAKER, KAN }

/** Riktning: FORSTA = främmande språk -> svenska (läsa/förstå), PRODUCERA = svenska -> främmande språk. */
enum class Direction { FORSTA, PRODUCERA }

@Serializable
data class Review(
    /** 0 = ej inlärd, 1 = 10 min, 2 = 1 dag, 3 = 3 dagar, 4 = 7 dagar, 5 = 14 dagar, 6 = 30 dagar, 7 = 60 dagar */
    val step: Int = 0,
    val dueAt: Long = 0L,
    val reps: Int = 0,
    val lapses: Int = 0,
    val lastAt: Long = 0L,
    /** Senaste högen: -1 ingen, annars Grade.ordinal */
    val lastGrade: Int = -1,
)

@Serializable
data class Word(
    val id: String,
    /** Ordet på språket man lär sig, t.ex. "adventure" */
    val term: String,
    /** Svenska, t.ex. "äventyr" */
    val translation: String,
    /** Exempelmening från läxan (valfri) */
    val example: String = "",
    /** Barnets egen mening */
    val ownSentence: String = "",
    val introduced: Boolean = false,
    val forsta: Review = Review(),
    val producera: Review = Review(),
    /** Antal gånger ordet stavats helt rätt i skrivläget */
    val spelledOk: Int = 0,
    val heard: Boolean = false,
) {
    fun review(d: Direction) = if (d == Direction.FORSTA) forsta else producera
    fun with(d: Direction, r: Review) = if (d == Direction.FORSTA) copy(forsta = r) else copy(producera = r)

    /** "När kan man verkligen en glosa?" – fem kontrollpunkter, 0..5 */
    fun masteryPoints(): Int {
        var p = 0
        if (forsta.step >= 2) p++                       // förstår när man läser
        if (producera.step >= 2) p++                    // översätter svenska -> främmande
        if (spelledOk > 0) p++                          // stavar rätt
        if (ownSentence.isNotBlank()) p++               // egen mening
        if (producera.step >= 5 && forsta.step >= 4) p++ // minns veckor senare
        return p
    }
}

@Serializable
data class Deck(
    val id: String,
    val title: String,
    /** Tesseract/TTS-kod för språket man lär sig: eng, deu, fra, spa */
    val lang: String = "eng",
    val createdAt: Long,
    /** Förhörsdag som epochDay, eller null */
    val testDay: Long? = null,
    val words: List<Word> = emptyList(),
    val archived: Boolean = false,
    /** epochDay -> genomförd typ av pass ("learn", "recall", "spell", "mock", "quick") */
    val doneDays: Map<Long, String> = emptyMap(),
)

@Serializable
data class Settings(
    val remindersOn: Boolean = true,
    /** Påminnelsetider i minuter efter midnatt */
    val reminderTimes: List<Int> = listOf(15 * 60 + 30, 19 * 60),
    val autoSpeak: Boolean = true,
    val newPerSession: Int = 8,
    val maxCardsPerSession: Int = 30,
)

@Serializable
data class AppData(
    val decks: List<Deck> = emptyList(),
    val settings: Settings = Settings(),
    /** Dagar (epochDay) då man tränat – för sviten */
    val practiceDays: Set<Long> = emptySet(),
    val version: Int = 1,
)

val LANGS = linkedMapOf(
    "eng" to "Engelska",
    "deu" to "Tyska",
    "fra" to "Franska",
    "spa" to "Spanska",
)
