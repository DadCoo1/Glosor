package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Uppslag på svenska, engelska och franska – helt offline.
 *  Svenska <-> engelska: Folkets lexikon (KTH, CC BY-SA 2.5) med svenska definitioner och exempel.
 *  Engelska <-> franska: gemensamma betydelser i WordNet / WOLF.
 *  Franska -> svenska går via engelska (markeras som det).
 */
object Lookup {

    /** Ett uppslag i Folkets lexikon. */
    data class Folk(
        val cls: String, val comment: String, val translations: List<String>, val definition: String,
        val examples: List<Pair<String, String>>, val synonyms: List<String>, val inflections: List<String>,
    )

    data class SvHit(val word: String, val entries: List<Folk>, val french: List<String>)
    data class EnHit(
        val word: String, val entries: List<Folk>, val senses: List<Sense>,
        val sentences: Map<String, List<String>>, val french: List<String>,
    )
    data class FrHit(val word: String, val gender: String, val senses: List<Sense>, val english: List<String>, val swedish: List<String>)
    data class Result(val query: String, val sv: SvHit?, val en: EnHit?, val fr: FrHit?) {
        val empty get() = sv == null && en == null && fr == null
    }

    data class Suggestion(val word: String, val lang: String)

    private fun s(o: JsonObject, k: String) = o[k]?.jsonPrimitive?.content ?: ""
    private fun list(o: JsonObject, k: String) = (o[k] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()

    private fun folk(raw: String): List<Folk> = try {
        Json.parseToJsonElement(raw).jsonArray.map { e ->
            val o = e.jsonObject
            Folk(
                cls = s(o, "c"), comment = s(o, "k"), translations = list(o, "t"), definition = s(o, "d"),
                examples = (o["e"] as? JsonArray)?.map { p -> p.jsonArray.let { it[0].jsonPrimitive.content to it[1].jsonPrimitive.content } } ?: emptyList(),
                synonyms = list(o, "s"), inflections = list(o, "i"),
            )
        }
    } catch (e: Exception) { emptyList() }

    /** "adventure (also of ...)" -> "adventure" */
    private fun bare(t: String) = t.replace(Regex("\\([^)]*\\)"), "").trim().trim(',', ';')

    private fun frenchFor(ctx: Context, englishWords: List<String>): List<String> {
        val m = Dictionary.table(ctx, "dict/en_fr.dict")
        val out = LinkedHashSet<String>()
        for (w in englishWords) {
            val raw = Dictionary.candidates(w, "eng").firstNotNullOfOrNull { m[it] } ?: continue
            try {
                Json.parseToJsonElement(raw).jsonArray.take(2).forEach { g -> g.jsonArray.take(2).forEach { out += it.jsonPrimitive.content } }
            } catch (_: Exception) {}
            if (out.size >= 5) break
        }
        return out.take(5)
    }

    fun search(ctx: Context, query: String): Result {
        val q = query.trim().lowercase().replace('’', '\'')
        if (q.isEmpty()) return Result(query, null, null, null)

        // Svenska (även böjda former: "äventyret" -> "äventyr")
        val sv = run {
            val m = Dictionary.table(ctx, "dict/sv.dict")
            val key = if (m.containsKey(q)) q else Dictionary.table(ctx, "dict/sv_infl.dict")[q]
            val raw = key?.let { m[it] } ?: return@run null
            val entries = folk(raw)
            val en = entries.flatMap { it.translations }.map { bare(it) }.filter { it.isNotEmpty() }
            SvHit(key, entries, frenchFor(ctx, en.take(3)))
        }

        // Engelska
        val en = run {
            val folkTable = Dictionary.table(ctx, "dict/en_sv.dict")
            val cands = Dictionary.candidates(q, "eng")
            val key = cands.firstOrNull { folkTable.containsKey(it) }
            val entries = key?.let { folk(folkTable[it]!!) } ?: emptyList()
            val senses = Dictionary.lookup(ctx, q, "eng")
            if (entries.isEmpty() && senses.isEmpty()) return@run null
            val word = key ?: cands.first()
            EnHit(word, entries, senses, Dictionary.sentences(ctx, word), frenchFor(ctx, listOf(word)))
        }

        // Franska
        val fr = run {
            val senses = Dictionary.lookup(ctx, q, "fra")
            val feTable = Dictionary.table(ctx, "dict/fr_en.dict")
            val cands = Dictionary.candidates(q, "fra")
            val key = cands.firstOrNull { feTable.containsKey(it) }
            val english = key?.let { k ->
                try { Json.parseToJsonElement(feTable[k]!!).jsonArray.map { it.jsonPrimitive.content } } catch (_: Exception) { null }
            } ?: emptyList()
            val gender = Dictionary.gender(ctx, q)
            if (senses.isEmpty() && english.isEmpty() && gender.isEmpty()) return@run null
            // Svenska via engelska
            val folkTable = Dictionary.table(ctx, "dict/en_sv.dict")
            val swedish = LinkedHashSet<String>()
            for (e in english.take(2)) {
                folkTable[e.lowercase()]?.let { raw -> folk(raw).firstOrNull()?.translations?.take(2)?.forEach { swedish += bare(it) } }
            }
            FrHit(key ?: cands.getOrElse(1) { q }, gender, senses, english, swedish.filter { it.isNotEmpty() })
        }
        return Result(query, sv, en, fr)
    }

    // --- Förslag medan man skriver ---
    private val sorted = HashMap<String, List<String>>()

    private fun keys(ctx: Context, asset: String): List<String> = synchronized(sorted) {
        sorted.getOrPut(asset) { Dictionary.table(ctx, asset).keys.sorted() }
    }

    private fun prefix(list: List<String>, p: String, n: Int): List<String> {
        var i = list.binarySearch(p).let { if (it < 0) -it - 1 else it }
        val out = mutableListOf<String>()
        while (i < list.size && out.size < n && list[i].startsWith(p)) { out += list[i]; i++ }
        return out
    }

    fun suggest(ctx: Context, query: String, n: Int = 4): List<Suggestion> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return prefix(keys(ctx, "dict/sv.dict"), q, n).map { Suggestion(it, "swe") } +
            prefix(keys(ctx, "dict/en_sv.dict"), q, n).map { Suggestion(it, "eng") } +
            prefix(keys(ctx, "dict/fr_en.dict"), q, n).map { Suggestion(it, "fra") }
    }
}
