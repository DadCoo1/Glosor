package se.dadcoo.glosor.learn

import se.dadcoo.glosor.data.Dictionary
import se.dadcoo.glosor.data.Grade
import java.text.Normalizer

object AnswerCheck {

    /** [synonym] = svaret var en synonym (godtas i synonymläge men räknas inte som rättstavning av läxans ord). */
    data class Result(val grade: Grade, val message: String, val synonym: Boolean = false, val exact: Boolean = false, val article: Boolean = false)

    fun norm(s: String): String = s.trim().lowercase()
        .replace('’', '\'').replace('`', '\'')
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\b([ldsnjmtc])' "), "$1'")   // franska: "l' école" -> "l'école"
        .trim(' ', '.', '!', '?', ',', ';')

    private fun stripAccents(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Alternativa rätta svar: "big / large", "big, large", "(to) run" */
    fun alternatives(expected: String): List<String> {
        val parts = expected.split('/', ',', ';').map { norm(it) }.filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        for (p in parts) {
            out += p
            val noParens = p.replace(Regex("\\([^)]*\\)"), "").replace(Regex("\\s+"), " ").trim()
            if (noParens.isNotEmpty()) out += noParens
            out += p.replace("(", "").replace(")", "").trim()
            if (noParens.startsWith("to ")) out += noParens.removePrefix("to ")
            listOf("a ", "an ", "the ", "der ", "die ", "das ", "le ", "la ", "les ", "l'", "un ", "une ", "des ", "du ", "el ", "los ", "las ")
                .firstOrNull { noParens.startsWith(it) }?.let { out += noParens.removePrefix(it).trim() }
        }
        return out.distinct()
    }

    private fun stripFr(s: String): String {
        val art = Dictionary.frArticle(s) ?: return s
        return s.removePrefix(art).trim()
    }

    fun check(answer: String, expected: String, synonyms: List<String> = emptyList(), lang: String = "eng"): Result {
        val a = norm(answer)
        if (a.isEmpty()) return Result(Grade.KAN_INTE, "Rätt svar:")
        // Franska: artikeln (och därmed genus) hör till glosan
        if (lang == "fra") {
            val exp = norm(expected.split('/', ',', ';').first())
            val expArt = Dictionary.frArticle(exp)
            val ansArt = Dictionary.frArticle(a)
            if (expArt != null && stripFr(a) == stripFr(exp) && ansArt != expArt) {
                return if (ansArt == null) Result(Grade.OSAKER, "Rätt ord – men glöm inte artikeln:", article = true)
                       else Result(Grade.OSAKER, "Fel artikel – det heter:", article = true)
            }
        }
        val alts = alternatives(expected)
        if (alts.isEmpty()) return Result(Grade.KAN_INTE, "Rätt svar:")
        if (alts.any { it == a }) return Result(Grade.KAN, "Helt rätt – och rätt stavat!", exact = true)
        if (synonyms.any { norm(it) == a }) return Result(Grade.KAN, "Rätt – det är en synonym! Läxans ord är:", synonym = true)
        if (alts.any { stripAccents(it) == stripAccents(a) }) return Result(Grade.OSAKER, "Nästan – kolla accenterna.")
        val best = alts.minOf { levenshtein(it, a) }
        val tolerance = if (alts.minOf { it.length } >= 6) 2 else 1
        return if (best <= tolerance) Result(Grade.OSAKER, "Nästan – kolla stavningen.")
        else Result(Grade.KAN_INTE, "Inte riktigt. Rätt svar:")
    }

    /** Närmaste av glosans skrivsätt, som det står i listan (med artikel och versaler). */
    fun closestFull(answer: String, expected: String): String {
        val a = norm(answer)
        val parts = expected.split('/', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        return parts.minByOrNull { levenshtein(norm(it), a) } ?: expected.trim()
    }

    /** Närmaste rätta stavning (av alternativen) till svaret. */
    fun closest(answer: String, expected: String): String {
        val a = norm(answer)
        return alternatives(expected).minByOrNull { levenshtein(it, a) } ?: expected
    }

    /**
     * Bokstav för bokstav: för varje tecken i rätt stavning, true om det fanns
     * på rätt plats i svaret (enligt längsta gemensamma delsekvens).
     */
    fun letterDiff(answer: String, correct: String): List<Pair<Char, Boolean>> {
        val a = answer.lowercase(); val c = correct.lowercase()
        val dp = Array(a.length + 1) { IntArray(c.length + 1) }
        for (i in a.indices.reversed()) for (j in c.indices.reversed())
            dp[i][j] = if (a[i] == c[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        val ok = BooleanArray(c.length)
        var i = 0; var j = 0
        while (i < a.length && j < c.length) {
            when {
                a[i] == c[j] -> { ok[j] = true; i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> i++
                else -> j++
            }
        }
        return correct.mapIndexed { k, ch -> ch to ok[k] }
    }

    fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
}
