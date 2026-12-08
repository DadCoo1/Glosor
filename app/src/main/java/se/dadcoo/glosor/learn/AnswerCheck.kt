package se.dadcoo.glosor.learn

import se.dadcoo.glosor.data.Grade
import java.text.Normalizer

object AnswerCheck {

    data class Result(val grade: Grade, val message: String)

    private fun norm(s: String): String = s.trim().lowercase()
        .replace('’', '\'').replace('`', '\'')
        .replace(Regex("\\s+"), " ")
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
            val keepParens = p.replace("(", "").replace(")", "").trim()
            out += keepParens
            if (noParens.startsWith("to ")) out += noParens.removePrefix("to ")
            listOf("a ", "an ", "the ", "der ", "die ", "das ", "le ", "la ", "les ", "un ", "une ", "el ", "los ", "las ")
                .firstOrNull { noParens.startsWith(it) }?.let { out += noParens.removePrefix(it) }
        }
        return out.distinct()
    }

    fun check(answer: String, expected: String): Result {
        val a = norm(answer)
        if (a.isEmpty()) return Result(Grade.KAN_INTE, "Rätt svar:")
        val alts = alternatives(expected)
        if (alts.any { it == a }) return Result(Grade.KAN, "Helt rätt!")
        if (alts.any { stripAccents(it) == stripAccents(a) }) return Result(Grade.OSAKER, "Nästan – kolla accenterna.")
        val best = alts.minOf { levenshtein(it, a) }
        val tolerance = if (alts.minOf { it.length } >= 6) 2 else 1
        return if (best <= tolerance) Result(Grade.OSAKER, "Nästan – kolla stavningen.")
        else Result(Grade.KAN_INTE, "Inte riktigt. Rätt svar:")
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
