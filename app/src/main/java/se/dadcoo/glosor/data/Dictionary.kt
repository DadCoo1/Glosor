package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.util.zip.GZIPInputStream

/**
 * Inbyggd engelsk ordbok (WordNet 3.0, ca 74 000 vanliga ord): förklaringar,
 * exempelmeningar och synonymer. Läses från appens assets – inget nätverk.
 */
object Dictionary {
    @Volatile private var map: Map<String, String>? = null

    private fun load(ctx: Context): Map<String, String> = map ?: synchronized(this) {
        map ?: HashMap<String, String>(90_000).also { m ->
            GZIPInputStream(ctx.assets.open("dict/en.tsv.gz")).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) m[line.substring(0, tab)] = line.substring(tab + 1)
                }
            }
            map = m
        }
    }

    private fun candidates(term: String): List<String> {
        val first = term.split('/', ',', ';', '(').first().trim().lowercase()
            .replace('’', '\'').trim('.', '!', '?')
        val base = first.removePrefix("to ").removePrefix("a ").removePrefix("an ").removePrefix("the ").trim()
        val out = mutableListOf(first, base)
        // Enkla böjningar
        if (base.endsWith("ies")) out += base.dropLast(3) + "y"
        if (base.endsWith("es")) out += base.dropLast(2)
        if (base.endsWith("s")) out += base.dropLast(1)
        if (base.endsWith("ed")) { out += base.dropLast(2); out += base.dropLast(1) }
        if (base.endsWith("ing")) { out += base.dropLast(3); out += base.dropLast(3) + "e" }
        return out.filter { it.isNotEmpty() }.distinct()
    }

    /** Slå upp ett ord. "to run" föredrar verb, "a dog" föredrar substantiv. */
    fun lookup(ctx: Context, term: String): List<Sense> {
        val m = load(ctx)
        val raw = candidates(term).firstNotNullOfOrNull { m[it] } ?: return emptyList()
        val senses = try {
            Json.parseToJsonElement(raw).jsonArray.map { s ->
                val a = s.jsonArray
                Sense(
                    pos = a[0].jsonPrimitive.content,
                    definition = a[1].jsonPrimitive.content,
                    examples = (a[2] as JsonArray).map { it.jsonPrimitive.content },
                    synonyms = (a[3] as JsonArray).map { it.jsonPrimitive.content },
                )
            }
        } catch (e: Exception) { return emptyList() }
        val t = term.trim().lowercase()
        val prefer = when {
            t.startsWith("to ") -> "verb"
            t.startsWith("a ") || t.startsWith("an ") || t.startsWith("the ") -> "noun"
            else -> null
        }
        return if (prefer == null) senses else senses.sortedBy { if (it.pos == prefer) 0 else 1 }
    }

    /** Fyll i ordboksdata för ord som saknar det (bara engelska). */
    fun enrich(ctx: Context, deck: Deck): Deck {
        if (deck.lang != "eng" || deck.words.all { it.lookedUp }) return deck
        return deck.copy(words = deck.words.map { w ->
            if (w.lookedUp) w else w.copy(senses = lookup(ctx, w.term), senseIdx = 0, lookedUp = true)
        })
    }
}
