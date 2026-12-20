package se.dadcoo.glosor.data

import kotlinx.serialization.Serializable

/** Vilken hög kortet hamnade i efter ett försök. */
enum class Grade { KAN_INTE, OSAKER, KAN }

/**
 * Riktning:
 *  FORSTA    = läsa ordet på främmande språk -> förstå (svenska)
 *  PRODUCERA = svenska -> främmande språk
 *  HORA      = höra ordet uppläst -> förstå
 */
enum class Direction { FORSTA, PRODUCERA, HORA }

@Serializable
data class Review(
    /** 0 = ej testad, 1 = 10 min, 2 = 1 dag, 3 = 3 dagar, 4 = 7 dagar, 5 = 14 dagar, 6 = 30 dagar, 7 = 60 dagar */
    val step: Int = 0,
    val dueAt: Long = 0L,
    val reps: Int = 0,
    val lapses: Int = 0,
    val lastAt: Long = 0L,
    /** Senaste högen: -1 ingen, annars Grade.ordinal */
    val lastGrade: Int = -1,
)

/** En betydelse ur ordboken (eller egen). */
@Serializable
data class Sense(
    val pos: String = "",
    val definition: String = "",
    val examples: List<String> = emptyList(),
    val synonyms: List<String> = emptyList(),
)

@Serializable
data class Word(
    val id: String,
    /** Ordet på språket man lär sig, t.ex. "adventure" */
    val term: String,
    /** Svenska, t.ex. "äventyr" */
    val translation: String,
    /** Exempelmening från läxan eller egen (visas på gloskortet) */
    val example: String = "",
    /** Barnets egen mening */
    val ownSentence: String = "",
    /** Egen förklaring (t.ex. på svenska) */
    val explanation: String = "",
    /** Egna synonymer utöver ordbokens */
    val extraSynonyms: List<String> = emptyList(),
    /** Betydelser från den inbyggda ordboken */
    val senses: List<Sense> = emptyList(),
    val senseIdx: Int = 0,
    val lookedUp: Boolean = false,
    /** Riktiga exempelmeningar med ordet (ur inbyggd meningssamling) */
    val corpusExamples: List<String> = emptyList(),
    /** Exempelmeningar per ordklass: "n", "v", "a", "r" */
    val corpusByPos: Map<String, List<String>> = emptyMap(),
    /** Version av ordboken som ordet slogs upp i – ny version = slå upp igen */
    val dictVersion: Int = 0,
    /** Franska substantiv: "m", "f", "fm" eller "" */
    val gender: String = "",
    val genderOk: Int = 0,
    val introduced: Boolean = false,
    val forsta: Review = Review(),
    val producera: Review = Review(),
    val hora: Review = Review(),
    /** Antal gånger ordet stavats helt rätt utan hjälp */
    val spelledOk: Int = 0,
    /** Antal gånger ordet uttalats rätt (taligenkänning eller egen bedömning efter jämförelse) */
    val pronouncedOk: Int = 0,
    val synonymOk: Int = 0,
    val contextOk: Int = 0,
    val heard: Boolean = false,
    /** När ordet lärdes in (millisekunder), för "minnas flera veckor senare" */
    val learnedAt: Long = 0L,
) {
    fun review(d: Direction) = when (d) {
        Direction.FORSTA -> forsta
        Direction.PRODUCERA -> producera
        Direction.HORA -> hora
    }

    fun with(d: Direction, r: Review) = when (d) {
        Direction.FORSTA -> copy(forsta = r)
        Direction.PRODUCERA -> copy(producera = r)
        Direction.HORA -> copy(hora = r)
    }

    val sense: Sense? get() = senses.getOrNull(senseIdx) ?: senses.firstOrNull()

    fun allSynonyms(): List<String> =
        (extraSynonyms + (sense?.synonyms ?: emptyList()))
            .map { it.trim() }.filter { it.isNotEmpty() && !it.equals(term, true) }.distinct()

    /**
     * Meningar där ordet används i den valda betydelsen: egen, läxans, ordbokens exempel för
     * just den betydelsen och meningssamlingens meningar med samma ordklass.
     * Dubbletter (samma mening med annan versal eller skiljetecken) tas bort.
     */
    fun contextSentences(): List<String> {
        val pos = posCode(sense?.pos)
        val corpus = if (pos != null) corpusByPos[pos] ?: emptyList()
                     else if (senses.isEmpty()) corpusByPos.values.flatten() else emptyList()
        val seen = HashSet<String>()
        return (listOf(ownSentence, example) + (sense?.examples ?: emptyList()) + corpus)
            .filter { it.isNotBlank() && containsWord(it, term) }
            .filter { seen.add(it.lowercase().replace(Regex("[^\\p{L}]+"), " ").trim()) }
    }

    /** Bästa meningen att visa på gloskortet. */
    fun contextSentence(): String = when {
        ownSentence.isNotBlank() -> ownSentence
        example.isNotBlank() -> example
        else -> contextSentences().firstOrNull() ?: ""
    }

    /** Punkt 6 – "När kan man verkligen en glosa?" */
    fun checkpoints(): List<Pair<Checkpoint, Boolean>> = listOf(
        Checkpoint.HORA to (hora.step >= 2),
        Checkpoint.LASA to (forsta.step >= 2),
        Checkpoint.OVERSATTA to (producera.step >= 2),
        Checkpoint.UTTALA to (pronouncedOk >= 1),
        Checkpoint.STAVA to (spelledOk >= 2),
        Checkpoint.MENING to (ownSentence.isNotBlank() && containsWord(ownSentence, term)),
        Checkpoint.MINNAS to (producera.step >= 5 && forsta.step >= 4 &&
            (learnedAt == 0L || System.currentTimeMillis() - learnedAt >= 14L * 24 * 60 * 60 * 1000)),
    )

    fun missing(c: Checkpoint) = checkpoints().first { it.first == c }.second.not()

    /** Kunskap finns först när alla punkterna är uppfyllda. */
    fun isKnown() = checkpoints().all { it.second }
}

enum class Checkpoint(val label: String, val short: String) {
    HORA("Förstå ordet när man hör det", "höra"),
    LASA("Förstå ordet när man läser det", "läsa"),
    OVERSATTA("Översätta från svenska", "översätta"),
    UTTALA("Uttala det korrekt", "uttala"),
    STAVA("Stava det korrekt", "stava"),
    MENING("Använda det i en egen mening", "mening"),
    MINNAS("Minnas det flera veckor senare", "minnas"),
}

/** Ordklass i ordboken -> kod i meningssamlingen. */
fun posCode(pos: String?): String? = when (pos) {
    "noun", "nom" -> "n"; "verb", "verbe" -> "v"; "adj" -> "a"; "adv" -> "r"; else -> null
}

/** Tillåtna böjningsändelser (inte valfria bokstäver: "tire" ska inte matcha "tired" av misstag i fel ord). */
const val INFLECTIONS = "(?:s|es|ed|d|ing|ies|ied|er|est|ly|x|e|es)?"

/** Finns ordet (i någon böjningsform) i meningen? */
fun containsWord(sentence: String, term: String): Boolean {
    val base = term.split('/', ',', ';').first().trim().lowercase()
        .removePrefix("to ").removePrefix("a ").removePrefix("an ").removePrefix("the ").trim()
        .let { b -> Dictionary.frArticle(b)?.let { art -> b.removePrefix(art).trim() } ?: b }
    if (base.isEmpty()) return false
    val stem = if (base.length >= 5 && base.endsWith("e")) base.dropLast(1) else if (base.endsWith("y")) base.dropLast(1) else base
    val r = Regex("(?i)(?<!\\p{L})(" + Regex.escape(base) + "|" + Regex.escape(stem) + ")" + INFLECTIONS + "(?!\\p{L})")
    return r.containsMatchIn(sentence)
}

@Serializable
data class Deck(
    val id: String,
    val title: String,
    /** Kod för språket man lär sig: eng, deu, fra, spa */
    val lang: String = "eng",
    val createdAt: Long,
    /** Förhörsdag som epochDay, eller null */
    val testDay: Long? = null,
    val words: List<Word> = emptyList(),
    val archived: Boolean = false,
    /** epochDay -> genomförd typ av pass */
    val doneDays: Map<Long, String> = emptyMap(),
)

@Serializable
data class Settings(
    val remindersOn: Boolean = true,
    /** Påminnelsetider i minuter efter midnatt */
    val reminderTimes: List<Int> = listOf(15 * 60 + 30, 19 * 60),
    val autoSpeak: Boolean = true,
    val newPerSession: Int = 8,
    /** Senast valda språk vid inläsning */
    val lastLang: String = "eng",
    val maxCardsPerSession: Int = 30,
    /** Synonymläge: tränar och godtar synonymer */
    val synonymMode: Boolean = false,
    /** Djupförståelse: förklaring och sammanhang på korten + lucktexter i passen */
    val deepMode: Boolean = true,
    /** Uttalsträning i passen */
    val pronunciation: Boolean = true,
    /** Har frågat om notisbehörighet */
    val askedNotifications: Boolean = false,
    /** Stavningsläge: skriv svaret på kortet innan det vänds (och diktamen i hörövningen) */
    val spellingMode: Boolean = false,
)

@Serializable
data class AppData(
    val decks: List<Deck> = emptyList(),
    val settings: Settings = Settings(),
    /** Dagar (epochDay) då man tränat – för sviten */
    val practiceDays: Set<Long> = emptySet(),
    /** Grammatik: resultat per ämne (id) */
    val grammarScores: Map<String, GrammarScore> = emptyMap(),
    /** Geografi: framsteg per land och övningstyp, läxor och kartlager */
    val geo: GeoProgress = GeoProgress(),
    val version: Int = 2,
)

/** Övningstyper i geografi. */
enum class GeoDrill(val title: String, val icon: String, val sub: String) {
    POINT("Peka ut landet", "👆", "Hitta landet på blindkartan"),
    CAPITAL("Skriv huvudstaden", "✍️", "Stava huvudstaden på svenska"),
    CAPITAL_COUNTRY("Vems huvudstad?", "🏛️", "Peka på landet som har huvudstaden"),
    FLAG("Vilken flagga?", "🚩", "Peka på landet som flaggan tillhör"),
    NEIGHBORS("Grannländer", "🤝", "Peka ut alla grannländer"),
    DRAG_FLAGS("Dra flaggorna", "🎯", "Dra flaggor till rätt land på kartan"),
}

@Serializable
data class GeoHomework(
    val id: String,
    /** Område, t.ex. "Europa" eller "Europa/Norden" */
    val area: String,
    val title: String,
    val testDay: Long? = null,
    val drills: List<GeoDrill> = listOf(GeoDrill.POINT, GeoDrill.CAPITAL),
    val createdAt: Long = System.currentTimeMillis(),
    val doneDays: Map<Long, String> = emptyMap(),
)

@Serializable
data class GeoProgress(
    /** Nyckel "ISO:DRILL" */
    val reviews: Map<String, Review> = emptyMap(),
    val homework: List<GeoHomework> = emptyList(),
    val layers: GeoLayerPrefs = GeoLayerPrefs(),
    val includeTerritories: Boolean = false,
    /** Maxläge: varje omgång tar med alla länder (huvudstäder, flaggor …) i det valda området */
    val maxMode: Boolean = false,
) {
    fun review(iso: String, d: GeoDrill) = reviews["$iso:${d.name}"]
}

@Serializable
data class GeoLayerPrefs(
    val names: Boolean = true, val capitals: Boolean = true, val cities: Boolean = false, val flags: Boolean = false,
    val rivers: Boolean = false, val lakes: Boolean = false, val mountains: Boolean = false, val progress: Boolean = false,
)

val LANGS = linkedMapOf(
    "eng" to "Engelska",
    "deu" to "Tyska",
    "fra" to "Franska",
    "spa" to "Spanska",
)

/** Artikeln som ska visas för ett franskt substantiv, t.ex. "la" eller "l'" – null om glosan redan har artikel eller genus är okänt. */
fun Word.frDisplayArticle(): String? {
    if (Dictionary.frArticle(term) != null) return null
    val first = term.trim().lowercase().firstOrNull() ?: return null
    val vowel = first in "aeiouyhàâäéèêëîïôöùûü"
    return when (gender) {
        "m" -> if (vowel) "l'" else "le"
        "f" -> if (vowel) "l'" else "la"
        "fm" -> "le/la"
        else -> null
    }
}

fun genderLabel(g: String) = when (g) { "m" -> "maskulinum"; "f" -> "femininum"; "fm" -> "både le och la"; else -> "" }
