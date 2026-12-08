package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.zip.GZIPInputStream

/**
 * Inbyggda ordböcker – allt ligger i appen, inget nätverk.
 *  Engelska: WordNet 3.0 (förklaringar, synonymer) + exempelmeningar (Brown, Gutenberg, WordNet).
 *  Franska:  WOLF/Open Multilingual Wordnet (betydelse på engelska, franska synonymer) + genus ur Lefff.
 *
 * Filerna heter .dict (inte .gz) eftersom byggverktyget annars packar upp och döper om dem.
 */
object Dictionary {
    const val VERSION = 4
    private val cache = HashMap<String, Map<String, String>>()

    private fun table(ctx: Context, asset: String): Map<String, String> = synchronized(cache) {
        cache.getOrPut(asset) {
            val m = HashMap<String, String>(90_000)
            GZIPInputStream(ctx.assets.open(asset)).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) m[line.substring(0, tab)] = line.substring(tab + 1)
                }
            }
            m
        }
    }

    private val EN_ARTICLES = listOf("to ", "a ", "an ", "the ")
    private val FR_ARTICLES = listOf("le ", "la ", "les ", "l'", "l’", "un ", "une ", "des ", "du ", "de la ", "de l'", "se ", "s'", "s’")

    /** Fransk artikel i början av glosan, t.ex. "la" i "la maison". */
    fun frArticle(term: String): String? {
        val t = term.trim().lowercase()
        return FR_ARTICLES.firstOrNull { t.startsWith(it) }?.trim()?.replace('’', '\'')
    }

    private fun candidates(term: String, lang: String): List<String> {
        val first = term.split('/', ',', ';', '(').first().trim().lowercase()
            .replace('’', '\'').trim('.', '!', '?')
        val articles = if (lang == "fra") FR_ARTICLES.map { it.replace('’', '\'') } else EN_ARTICLES
        var base = first
        articles.firstOrNull { base.startsWith(it) }?.let { base = base.removePrefix(it).trim() }
        val out = mutableListOf(first, base)
        if (lang == "fra") {
            if (base.endsWith("s") || base.endsWith("x")) out += base.dropLast(1)
            if (base.endsWith("aux")) out += base.dropLast(3) + "al"
            if (base.endsWith("e")) out += base.dropLast(1)               // femininform av adjektiv
            if (base.endsWith("euse")) out += base.dropLast(4) + "eux"
            if (base.endsWith("ive")) out += base.dropLast(3) + "if"
            return out.filter { it.isNotEmpty() }.distinct()
        }
        // Engelska: enkla böjningar
        if (base.endsWith("ies")) out += base.dropLast(3) + "y"
        if (base.endsWith("es")) out += base.dropLast(2)
        if (base.endsWith("s")) out += base.dropLast(1)
        if (base.endsWith("ed")) { out += base.dropLast(2); out += base.dropLast(1) }
        if (base.endsWith("ing")) { out += base.dropLast(3); out += base.dropLast(3) + "e" }
        // Brittisk stavning (som i skolböcker) -> amerikansk (som i ordboken)
        if (base.endsWith("our")) out += base.dropLast(3) + "or"
        if (base.endsWith("ourite")) out += base.dropLast(6) + "orite"
        if (base.endsWith("tre")) out += base.dropLast(3) + "ter"
        if (base.endsWith("ise")) out += base.dropLast(3) + "ize"
        if (base.endsWith("yse")) out += base.dropLast(3) + "yze"
        if (base.endsWith("ogue")) out += base.dropLast(2)
        if (base.endsWith("lled")) out += base.dropLast(3) + "ed"
        if (base.endsWith("lling")) out += base.dropLast(4) + "ing"
        out += base.replace("our", "or")
        return out.filter { it.isNotEmpty() }.distinct()
    }

    /** Slå upp ett ord. "to run"/"se laver" föredrar verb, "a dog"/"la maison" föredrar substantiv. */
    fun lookup(ctx: Context, term: String, lang: String = "eng"): List<Sense> {
        val asset = when (lang) { "eng" -> "dict/en.dict"; "fra" -> "dict/fr.dict"; else -> return emptyList() }
        val m = table(ctx, asset)
        val raw = candidates(term, lang).firstNotNullOfOrNull { m[it] } ?: return emptyList()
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
        val fr = if (lang == "fra") frArticle(t) else null
        val prefer = when {
            t.startsWith("to ") || fr == "se" || fr == "s'" -> setOf("verb", "verbe")
            EN_ARTICLES.drop(1).any { t.startsWith(it) } || fr != null -> setOf("noun", "nom")
            else -> null
        }
        return if (prefer == null) senses else senses.sortedBy { if (it.pos in prefer) 0 else 1 }
    }

    /** Genus för ett franskt substantiv: "m", "f", "fm" (båda) eller "" (okänt). */
    fun gender(ctx: Context, term: String): String {
        when (frArticle(term)) {
            "le", "un", "du" -> return "m"
            "la", "une" -> return "f"
        }
        val m = table(ctx, "dict/frg.dict")
        return candidates(term, "fra").firstNotNullOfOrNull { m[it] } ?: ""
    }

    /** Riktiga engelska meningar med ordet, per ordklass (Brown-korpusen, Gutenberg och WordNet). */
    fun sentences(ctx: Context, term: String): Map<String, List<String>> {
        val m = table(ctx, "dict/ex.dict")
        val raw = candidates(term, "eng").firstNotNullOfOrNull { m[it] } ?: return emptyMap()
        return try {
            Json.parseToJsonElement(raw).jsonObject.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content } }
        } catch (e: Exception) { emptyMap() }
    }

    fun supported(lang: String) = lang == "eng" || lang == "fra"

    fun needs(w: Word) = !w.lookedUp || w.dictVersion < VERSION

    /** Fyll i ordboksdata för ord som saknar det. */
    fun enrich(ctx: Context, deck: Deck): Deck {
        if (!supported(deck.lang) || deck.words.none { needs(it) }) return deck
        return deck.copy(words = deck.words.map { w ->
            if (!needs(w)) w else try {
                w.copy(
                    senses = lookup(ctx, w.term, deck.lang),
                    senseIdx = if (w.lookedUp) w.senseIdx else 0,
                    corpusExamples = emptyList(),
                    corpusByPos = if (deck.lang == "eng") sentences(ctx, w.term) else emptyMap(),
                    gender = if (deck.lang == "fra") gender(ctx, w.term) else "",
                    lookedUp = true, dictVersion = VERSION,
                )
            } catch (e: Exception) { w.copy(lookedUp = true, dictVersion = VERSION) }
        })
    }

    /** Kopiera in uppslagna fält till ordet (används när uppslaget gjorts i bakgrunden). */
    fun merge(w: Word, e: Word): Word = w.copy(
        senses = e.senses, senseIdx = e.senseIdx, corpusExamples = e.corpusExamples, corpusByPos = e.corpusByPos,
        gender = e.gender, lookedUp = true, dictVersion = e.dictVersion,
    )
}
