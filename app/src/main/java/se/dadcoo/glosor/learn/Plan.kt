package se.dadcoo.glosor.learn

import se.dadcoo.glosor.data.AppData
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
    data class Recall(override val deckId: String, override val wordId: String, val dir: Direction,
                      override val phase: String, val requeue: Boolean = true) : Step
    data class Write(override val deckId: String, override val wordId: String,
                     override val phase: String = "Skriv orden", val requeue: Boolean = true, val mock: Boolean = false) : Step
    data class Sentence(override val deckId: String, override val wordId: String, override val phase: String = "Egen mening") : Step
}

object SessionBuilder {

    private fun weakness(w: Word) = w.producera.lapses * 3 + w.forsta.lapses * 2 + (7 - w.producera.step) +
        if (w.producera.lastGrade == 0) 4 else 0

    fun build(kind: Kind, decks: List<Deck>, s: Settings, onlyWordIds: Set<String>? = null): List<Step> {
        val steps = mutableListOf<Step>()
        val now = System.currentTimeMillis()
        fun words(d: Deck) = d.words.filter { onlyWordIds == null || it.id in onlyWordIds }
        if (decks.isEmpty()) return emptyList()
        val toLang = decks.firstOrNull()?.let { "Svenska → " + Planner.langName(it) } ?: "Svenska → engelska"
        val fromLang = decks.firstOrNull()?.let { Planner.langName(it).replaceFirstChar { c -> c.uppercase() } + " → svenska" } ?: "Engelska → svenska"

        when (kind) {
            Kind.LEARN -> {
                val d = decks.first()
                val fresh = words(d).filter { !it.introduced }
                // Lär in i små grupper om 5: läs/lyssna -> återkalla direkt
                fresh.chunked(5).forEach { chunk ->
                    chunk.forEach { steps += Step.Intro(d.id, it.id) }
                    chunk.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
                    chunk.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) }
                }
                // Ord som redan var inlärda men är dags
                words(d).filter { it.introduced && Scheduler.isDue(it.producera, now) }.shuffled()
                    .forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
            }
            Kind.RECALL -> {
                val d = decks.first()
                val ws = words(d).filter { it.introduced }
                ws.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, toLang) }
                ws.filter { it.forsta.step < 3 }.shuffled().forEach { steps += Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) }
                ws.sortedByDescending { weakness(it) }.take(5).forEach { steps += Step.Write(d.id, it.id) }
                ws.filter { it.ownSentence.isBlank() }.sortedByDescending { weakness(it) }.take(1)
                    .forEach { steps += Step.Sentence(d.id, it.id) }
            }
            Kind.SPELL -> {
                val d = decks.first()
                val ws = words(d).filter { it.introduced }
                ws.sortedByDescending { weakness(it) }.take(6).forEach { steps += Step.Recall(d.id, it.id, Direction.PRODUCERA, "Svåra ord") }
                ws.shuffled().forEach { steps += Step.Write(d.id, it.id, "Stavning") }
                ws.filter { it.ownSentence.isBlank() }.sortedByDescending { weakness(it) }.take(2)
                    .forEach { steps += Step.Sentence(d.id, it.id) }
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
                    ws.map { Step.Recall(d.id, it.id, Direction.FORSTA, fromLang) }).shuffled()
                    .forEach { steps += it }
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
                    }
                }
                val capped = recalls.shuffled().take(s.maxCardsPerSession)
                steps += capped
                val weak = decks.flatMap { d -> words(d).filter { it.introduced && it.producera.lapses > 0 }.map { d to it } }
                    .sortedByDescending { weakness(it.second) }
                weak.take(3).forEach { (d, w) -> steps += Step.Write(d.id, w.id) }
                weak.firstOrNull { it.second.ownSentence.isBlank() }?.let { (d, w) -> steps += Step.Sentence(d.id, w.id) }
            }
        }
        return steps
    }
}
