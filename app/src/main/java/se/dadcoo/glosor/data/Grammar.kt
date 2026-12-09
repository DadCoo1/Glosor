package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Grammatikdelen: innehållet ligger som JSON i assets/grammar (svenska, engelska, franska). */
@Serializable data class GrammarBook(val lang: String, val title: String, val topics: List<GTopic>)
@Serializable data class GTopic(
    val id: String, val icon: String = "", val title: String, val intro: String = "",
    val sections: List<GSection> = emptyList(), val mnemonics: List<GMnemonic> = emptyList(), val quiz: List<GQuestion> = emptyList(),
)
@Serializable data class GSection(val h: String = "", val text: String = "", val table: List<List<String>> = emptyList(), val examples: List<GExample> = emptyList())
@Serializable data class GExample(val t: String, val sv: String = "")
@Serializable data class GMnemonic(val title: String, val text: String)
@Serializable data class GQuestion(val q: String, val o: List<String>, val a: Int, val why: String = "")

/** Resultat på självtestet för ett grammatikämne. */
@Serializable data class GrammarScore(val best: Int = 0, val last: Int = 0, val lastAt: Long = 0L, val attempts: Int = 0)

object Grammar {
    val LANGS = listOf("swe" to "Svenska", "eng" to "Engelska", "fra" to "Franska")
    private val cache = HashMap<String, GrammarBook>()
    private val json = Json { ignoreUnknownKeys = true }

    fun book(ctx: Context, lang: String): GrammarBook = synchronized(cache) {
        cache.getOrPut(lang) {
            json.decodeFromString(GrammarBook.serializer(), ctx.assets.open("grammar/$lang.json").bufferedReader().use { it.readText() })
        }
    }

    /** Dags att repetera? Inte testat, under 80 % senast, eller länge sedan (1, 3, 7, 14, 30 dagar efter antal lyckade försök). */
    fun needsReview(s: GrammarScore?): Boolean {
        if (s == null || s.attempts == 0) return false
        if (s.last < 80) return true
        val days = listOf(1, 3, 7, 14, 30).getOrElse(s.attempts - 1) { 30 }
        return System.currentTimeMillis() - s.lastAt > days * 24L * 60 * 60 * 1000
    }
}
