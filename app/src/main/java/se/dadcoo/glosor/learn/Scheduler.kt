package se.dadcoo.glosor.learn

import se.dadcoo.glosor.data.Deck
import se.dadcoo.glosor.data.Direction
import se.dadcoo.glosor.data.Grade
import se.dadcoo.glosor.data.Review
import java.time.LocalDate
import java.time.ZoneId

/**
 * Intervallrepetition enligt schemat: lär in -> 10 min -> 1 dag -> 3 dagar -> 7 dagar -> 14 dagar -> 30 dagar.
 *
 * Tre högar:
 *  KAN      – rätt direkt   -> nästa steg, repetera senare
 *  OSÄKER   – tvekar        -> ett steg tillbaka, repetera snart (senast i morgon)
 *  KAN INTE – svarar fel    -> tillbaka till 10 min, repetera ofta (och igen i samma pass)
 *
 * Fram till förhörsdagen tränas varje ord minst en gång per dag.
 */
object Scheduler {
    const val MINUTE = 60_000L
    private const val MAX_STEP = 7
    private val DAYS = mapOf(2 to 1L, 3 to 3L, 4 to 7L, 5 to 14L, 6 to 30L, 7 to 60L)

    fun today(): Long = LocalDate.now().toEpochDay()

    /** Kl 03:00 lokal tid den givna dagen – kort som förfaller "en dag" kan tränas hela den dagen. */
    fun dayStart(epochDay: Long): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 3 * 60 * MINUTE

    private fun dueForStep(step: Int, now: Long): Long =
        if (step <= 1) now + 10 * MINUTE else dayStart(today() + (DAYS[step] ?: 60L))

    fun grade(r: Review, g: Grade, now: Long = System.currentTimeMillis(), testDay: Long? = null): Review {
        val early = r.step > 0 && now < r.dueAt
        var step = r.step
        var due: Long
        var lapses = r.lapses
        when (g) {
            Grade.KAN -> {
                val planned = DAYS[step] ?: 0L
                val elapsedDays = (now - r.lastAt) / (24 * 60 * MINUTE).toDouble()
                if (early) {
                    // Extra träning före utsatt tid ska inte blåsa upp intervallet
                    due = r.dueAt
                } else if (step >= 2 && r.lastAt > 0 && elapsedDays < planned * 0.6) {
                    // Intervallet kortades (daglig träning inför förhöret): ordet sitter, men steget flyttas
                    // inte upp förrän det verkligen klarat det längre uppehållet.
                    due = dueForStep(step, now)
                } else {
                    step = (step + 1).coerceAtMost(MAX_STEP)
                    due = dueForStep(step, now)
                }
            }
            Grade.OSAKER -> {
                step = if (step <= 1) 1 else step - 1
                due = if (step <= 1) now + 10 * MINUTE else minOf(dueForStep(step, now), dayStart(today() + 1))
            }
            Grade.KAN_INTE -> {
                if (r.step > 0) lapses++
                step = 1
                due = now + 10 * MINUTE
            }
        }
        // Inför förhöret: minst en repetition per dag
        if (testDay != null && today() < testDay) due = minOf(due, dayStart(today() + 1))
        return r.copy(step = step, dueAt = due, reps = r.reps + 1, lapses = lapses, lastAt = now, lastGrade = g.ordinal)
    }

    /** Anropas bara för inlärda ord. Ett nyss inlärt ord (steg 0) är direkt dags för sitt första test. */
    fun isDue(r: Review, now: Long = System.currentTimeMillis()) = r.dueAt <= now

    fun dueCount(deck: Deck, now: Long = System.currentTimeMillis()): Int =
        deck.words.filter { it.introduced }.sumOf { w ->
            Direction.values().count { isDue(w.review(it), now) }
        }

    fun newCount(deck: Deck) = deck.words.count { !it.introduced }

    /** Antal ord där alla punkter i "När kan man verkligen en glosa?" är uppfyllda. */
    fun knownCount(deck: Deck): Int = deck.words.count { it.isKnown() }

    /** Andel ord som sitter svenska -> främmande språk i minst ett dygn. */
    fun readiness(deck: Deck): Float =
        if (deck.words.isEmpty()) 0f else deck.words.count { it.producera.step >= 2 }.toFloat() / deck.words.size
}
