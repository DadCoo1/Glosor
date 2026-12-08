package se.dadcoo.glosor.learn

import se.dadcoo.glosor.data.AppData
import se.dadcoo.glosor.data.Checkpoint
import se.dadcoo.glosor.data.Dictionary
import se.dadcoo.glosor.data.Deck
import se.dadcoo.glosor.data.Direction
import se.dadcoo.glosor.data.Settings
import se.dadcoo.glosor.data.Word

enum class Kind(val key: String) {
    LEARN("learn"),      // lär in samtliga glosor
    RECALL("recall"),    // aktiv återkallning
    SPELL("spell"),      // stavning och svåra ord
    MOCK("mock"),        // simulerat glosförhör
    QUICK("quick"),      // snabb repetition på förhörsdagen
    REVIEW("review"),    // intervallrepetition av allt som är dags (alla listor blandade)
    ALL("all"),          // öva hela listan, fritt
}

data class DayPlan(
    val deck: Deck?,
    val kind: Kind,
    val title: String,
    val hint: String,
    val minutes: Int,
    val cards: Int,
    val done: Boolean,
)

/** Veckoplanen inför förhöret, räknat bakåt från förhörsdagen (se inlärningsprinciperna). */
object Planner {

    fun kindFor(deck: Deck, today: Long = Scheduler.today()): Kind {
        val t = deck.testDay
        val allIntroduced = deck.words.all { it.introduced }
        if (t == null || today > t) return if (!allIntroduced) Kind.LEARN else Kind.REVIEW
        val left = t - today
        return when {
            left == 0L -> Kind.QUICK
            !allIntroduced -> Kind.LEARN
            left == 1L -> Kind.MOCK
            left == 2L -> Kind.SPELL
            else -> Kind.RECALL
        }
    }

    fun planFor(deck: Deck): DayPlan {
        val today = Scheduler.today()
        val kind = kindFor(deck, today)
        val n = deck.words.size
        val done = deck.doneDays.containsKey(today)
        val left = deck.testDay?.let { it - today }
        val (title, hint, min) = when (kind) {
            Kind.LEARN -> Triple("Lär in glosorna", "Läs, lyssna och säg orden högt – sedan testar vi direkt.", 15)
            Kind.RECALL -> Triple("Aktiv återkallning", "Svenska → ${langName(deck)} utan facit. Försök minnas innan du vänder kortet.", 10)
            Kind.SPELL -> Triple("Stavning och svåra ord", "Skriv orden. De som blir fel kommer tillbaka tills de sitter.", 10)
            Kind.MOCK -> Triple("Generalrepetition", "Ett simulerat glosförhör – precis som i morgon.", 10)
            Kind.QUICK -> Triple("Snabb repetition", "Förhör i dag! En snabb genomkörning, 3–5 minuter.", 4)
            Kind.REVIEW -> Triple("Repetera", "Befäst orden i långtidsminnet.", 5)
            Kind.ALL -> Triple("Öva hela listan", "", 10)
        }
        val leftText = when {
            left == null || left < 0 -> ""
            left == 0L -> " · Förhör i dag"
            left == 1L -> " · Förhör i morgon"
            else -> " · Förhör om $left dagar"
        }
        val cards = when (kind) {
            Kind.REVIEW -> Scheduler.dueCount(deck)
            else -> n
        }
        return DayPlan(deck, kind, title, hint + leftText, min, cards, done)
    }

    /** Dagens förslag: listor med förhör framför sig först, sedan en blandad repetition av äldre listor. */
    fun today(data: AppData): List<DayPlan> {
        val active = data.decks.filter { !it.archived && it.words.isNotEmpty() }
        val weekly = active.map { planFor(it) }.filter { it.kind != Kind.REVIEW }
            .sortedBy { it.deck?.testDay ?: Long.MAX_VALUE }
        val reviewDecks = active.filter { kindFor(it) == Kind.REVIEW }
        val due = reviewDecks.sumOf { Scheduler.dueCount(it) }
        val list = weekly.toMutableList()
        if (due > 0) list += DayPlan(null, Kind.REVIEW, "Repetera gamla glosor",
            "Blandat från tidigare veckor – så stannar orden kvar.", maxOf(2, due / 4), due, false)
        return list
    }

    fun langName(deck: Deck) = se.dadcoo.glosor.data.LANGS[deck.lang]?.lowercase() ?: "engelska"
}

/** Ett steg i ett träningspass. */
sealed interface Step {
    val deckId: String
    val wordId: String
    val phase: String

    data class Intro(override val deckId: String, override val wordId: String, override val phase: String = "Nya glosor") : Step
    /** Vänd kortet. Riktning HORA = man hör ordet och ska förstå det. */
    data class Recall(override val deckId: String, override val wordId: String, val dir: Direction,
                      override val phase: String, val requeue: Boolean = true) : Step
    /** Skriv ordet – rättstavning. */
    data class Write(override val deckId: String, override val wordId: String,
                     override val phase: String = "Skriv orden", val requeue: Boolean = true, val mock: Boolean = false,
                     /** Diktamen: man hör ordet och skriver det */
                     val dictation: Boolean = false) : Step
    /** Lyssna, säg ordet och jämför. */
    data class Pronounce(override val deckId: String, override val wordId: String, override val phase: String = "Uttal") : Step
    /** Ge en synonym. */
    data class Synonym(override val deckId: String, override val wordId: String, override val phase: String = "Synonymer") : Step
    /** Lucktext: fyll i ordet i en mening (djupförståelse). */
    data class Cloze(override val deckId: String, override val wordId: String, val sentence: String,
                     override val phase: String = "I ett sammanhang") : Step
    /** Franska: le eller la? (genus) */
    data class Gender(override val deckId: String, override val wordId: String, override val phase: String = "Un eller une?") : Step
    data class Sentence(override val deckId: String, override val wordId: String, override val phase: String = "Egen mening") : Step
}

object SessionBuilder {

    private fun weakness(w: Word) = w.producera.lapses * 3 + w.forsta.lapses * 2 + w.hora.lapses + (7 - w.producera.step) +
        (if (w.producera.lastGrade == 0) 4 else 0) + (if (w.spelledOk < 2) 2 else 0)

    /** En mening där ordet förekommer, för lucktext. */
    fun clozeSentence(w: Word): String? =
        (listOf(w.example) + w.contextSentences().shuffled())
            .firstOrNull { it.isNotBlank() && it != w.ownSentence && clozeSplit(it, w.term) != null }
            ?: w.ownSentence.takeIf { it.isNotBlank() && clozeSplit(it, w.term) != null }

    /** Delar meningen runt ordet: (före, ordet som står i meningen, efter) */
    fun clozeSplit(sentence: String, term: String): Triple<String, String, String>? {
        val base = term.split('/', ',', ';').first().trim().lowercase()
            .removePrefix("to ").removePrefix("a ").removePrefix("an ").removePrefix("the ").trim()
            .let { b -> Dictionary.frArticle(b)?.let { art -> b.removePrefix(art).trim() } ?: b }
        if (base.length < 2) return null
        val stem = if (base.length >= 5 && base.endsWith("e")) base.dropLast(1) else if (base.endsWith("y")) base.dropLast(1) else base
        val m = Regex("(?i)(?<!\\p{L})(?:" + Regex.escape(base) + "|" + Regex.escape(stem) + ")" + se.dadcoo.glosor.data.INFLECTIONS + "(?!\\p{L})")
            .find(sentence) ?: return null
        return Triple(sentence.substring(0, m.range.first), m.value, sentence.substring(m.range.last + 1))
    }

    fun build(kind: Kind, decks: List<Deck>, s: Settings, onlyWordIds: Set<String>? = null): List<Step> {
        val plain = buildPlain(kind, decks, s, onlyWordIds)
        if (!s.spellingMode) return plain
        // Stavningsläge: skriv svaret på kortet i stället för att bara vända det, och diktamen i hörövningen
        return plain.map { st ->
            when {
                st is Step.Recall && st.dir == Direction.PRODUCERA ->
                    Step.Write(st.deckId, st.wordId, "Skriv på kortet", requeue = st.requeue)
                st is Step.Recall && st.dir == Direction.HORA ->
                    Step.Write(st.deckId, st.wordId, "Diktamen", requeue = st.requeue, dictation = true)
                else -> st
            }
        }
    }

    private fun buildPlain(kind: Kind, decks: List<Deck>, s: Settings, onlyWordIds: Set<String>?): List<Step> {
        val steps = mutableListOf<Step>()
        val now = System.currentTimeMillis()
        fun words(d: Deck) = d.words.filter { onlyWordIds == null || it.id in onlyWordIds }
        if (decks.isEmpty()) return emptyList()
        val lname = Planner.langName(decks.first())
        val toLang = "Svenska → $lname"
        val fromLang = lname.replaceFirstChar { c -> c.uppercase() } + " → svenska"
        val listen = "Hör och förstå"

        /** Kompletterande övningar för punkterna i "När kan man en glosa?" som saknas. */
        fun extras(d: Deck, ws: List<Word>, pron: Int, syn: Int, cloze: Int, sentence: Int) {
            if (s.pronunciation) ws.filter { it.missing(Checkpoint.UTTALA) }.shuffled().take(pron)
                .forEach { steps += Step.Pronounce(d.id, it.id) }
            if (s.synonymMode) ws.filter { it.allSynonyms().isNotEmpty() }.sortedBy { it.synonymOk }.take(syn)
                .forEach { steps += Step.Synonym(d.id, it.id) }
            if (s.deepMode) ws.mapNotNull { w -> clozeSentence(w)?.let { w to it } }.sortedBy { it.first.contextOk }.take(cloze)
                .forEach { (w, sent) -> steps += Step.Cloze(d.id, w.id, sent) }
            ws.filter { it.missing(Checkpoint.MENING) }.sortedByDescending { weakness(it) }.take(sentence)
                .forEach { steps += Step.Sentence(d.id, it.id) }
            if (d.lang == "fra") ws.filter { it.gender == "m" || it.gender == "f" }.sortedBy { it.genderOk }.take(maxOf(3, pron + 1))
                .shuffled().forEach { steps += Step.Gender(d.id, it.id) }
        }

        when (kind) {
            Kind.LEARN -> {
                val d = decks.first()
                val fresh = words(d).filter { !it.introduced }
                // Lär in i små grupper om 5: läs, lyssna, säg högt -> återkalla direkt
                fresh.chunked(5).forEach { chunk ->
                    chunk.forEach { steps += Step.Intro(d.id, it.id) }
                    chunk.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
                    chunk.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) }
                }
                words(d).filter { it.introduced && Scheduler.isDue(it.producera, now) }.shuffled()
                    .forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
            }
            Kind.RECALL -> {
                val d = decks.first()
                val ws = words(d).filter { it.introduced }
                ws.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
                ws.filter { it.hora.step < 3 }.shuffled().take(10).forEach { steps += Step.Recall(d.id, it.id, Direction.HORA, listen) }
                ws.filter { it.forsta.step < 3 }.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) }
                ws.sortedByDescending { weakness(it) }.take(5).forEach { steps += Step.Write(d.id, it.id) }
                extras(d, ws, pron = 3, syn = 3, cloze = 3, sentence = 1)
            }
            Kind.SPELL -> {
                val d = decks.first()
                val ws = words(d).filter { it.introduced }
                if (!s.spellingMode) ws.sortedByDescending { weakness(it) }.take(6).forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, "Svåra ord") }
                ws.shuffled().forEach { steps += Step.Write(d.id, it.id, "Rättstavning") }
                extras(d, ws, pron = 4, syn = 2, cloze = 3, sentence = 2)
            }
            Kind.MOCK -> {
                val d = decks.first()
                words(d).shuffled().forEach { steps += Step.Write(d.id, it.id, "Glosförhör", requeue = false, mock = true) }
            }
            Kind.QUICK -> {
                val d = decks.first()
                words(d).shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, "Snabb repetition") }
            }
            Kind.ALL -> {
                val d = decks.first()
                val ws = words(d)
                ws.filter { !it.introduced }.forEach { steps += Step.Intro(d.id, it.id) }
                (ws.map { Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) } +
                    ws.map { Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) } +
                    ws.map { Step.Recall(d.id, it.id, Direction.HORA, listen) }).shuffled()
                    .forEach { steps += it }
                extras(d, ws, pron = 3, syn = 3, cloze = 3, sentence = 1)
            }
            Kind.REVIEW -> {
                // 10-minuterspasset: nytt -> svenska till främmande utan facit -> skriv -> fel ord -> egen mening
                val newOnes = decks.flatMap { d -> words(d).filter { !it.introduced }.map { d to it } }.take(s.newPerSession)
                newOnes.forEach { (d, w) -> steps += Step.Intro(d.id, w.id) }
                val recalls = mutableListOf<Step>()
                newOnes.forEach { (d, w) -> recalls += Step.Recall(d.id, w.id, Direction.PRODUCERA, "Svenska → främmande språk") }
                decks.forEach { d ->
                    words(d).filter { it.introduced }.forEach { w ->
                        if (Scheduler.isDue(w.producera, now)) recalls += Step.Recall(d.id, w.id, Direction.PRODUCERA, "Svenska → främmande språk")
                        if (Scheduler.isDue(w.forsta, now)) recalls += Step.Recall(d.id, w.id, Direction.FORSTA, "Till svenska")
                        if (Scheduler.isDue(w.hora, now)) recalls += Step.Recall(d.id, w.id, Direction.HORA, listen)
                    }
                }
                steps += recalls.shuffled().take(s.maxCardsPerSession)
                val weak = decks.flatMap { d -> words(d).filter { it.introduced && (it.producera.lapses > 0 || it.spelledOk < 2) }.map { d to it } }
                    .sortedByDescending { weakness(it.second) }
                weak.take(4).forEach { (d, w) -> steps += Step.Write(d.id, w.id) }
                decks.forEach { d -> extras(d, words(d).filter { it.introduced }, pron = 2, syn = 2, cloze = 2, sentence = 0) }
                weak.firstOrNull { it.second.missing(Checkpoint.MENING) }?.let { (d, w) -> steps += Step.Sentence(d.id, w.id) }
            }
        }
        return steps
    }
}
