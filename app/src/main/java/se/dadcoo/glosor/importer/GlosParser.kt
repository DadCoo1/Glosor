package se.dadcoo.glosor.importer

/** Gör om textrader (från OCR eller fil) till ordpar. */
object GlosParser {

    data class Pair(val term: String, val translation: String, val example: String = "")

    data class Result(val pairs: List<Pair>, val unpaired: List<String>)

    private val separators = listOf(
        Regex("\t+"),
        Regex("\\s+[–—]\\s*|\\s*[–—]\\s+"),
        Regex("\\s+-\\s+"),
        Regex("\\s*=\\s*"),
        Regex("\\s*:\\s+"),
        Regex("\\s*;\\s*"),
        Regex("\\s*\\|\\s*"),
        Regex("\\s{2,}"),
        Regex("\\s*[–—]\\s*"),
    )

    private val headerWords = Regex("(?i)\\b(vecka|veckans|glosor|gloslista|läxa|läxan|förhör|kapitel|chapter|unit|wordlist|words|namn)\\b")

    private fun clean(line: String): String = line
        .replace(Regex("^\\s*(\\d{1,3}[.)]|[•·*▪●o-])\\s+"), "")
        .replace(Regex("[ ]{2,}"), "  ")
        .trim()

    /** Skräp från skärmdumpar: klockslag, webbadresser, datum, sidnummer, menyrader. */
    private val junk = listOf(
        Regex("(?i)https?://|www\\.|\\.(se|eu|com|net|org|nu)\\b"),
        Regex("^\\s*\\d{1,2}[:.]\\d{2}\\b"),
        Regex("\\b\\d{4}-\\d{2}-\\d{2}\\b"),
        Regex("^\\s*\\d+\\s*/\\s*\\d+\\s*$"),
        Regex("(?i)utskrivbar|övning från|skriv ut|sida \\d"),
    )

    private fun isJunk(s: String): Boolean {
        if (junk.any { it.containsMatchIn(s) }) return true
        val letters = s.count { it.isLetter() }
        val other = s.count { !it.isLetter() && !it.isWhitespace() && it !in "'’-,.()/!?" }
        return letters < 2 || other > letters
    }

    fun parse(raw: List<String>): Result {
        val pairs = mutableListOf<Pair>()
        val unpaired = mutableListOf<String>()
        for (r in raw) {
            val line = clean(r)
            if (line.length < 2) continue
            if (line.all { !it.isLetter() }) continue
            if (isJunk(line)) continue
            var parts: List<String>? = null
            for (sep in separators) {
                val p = line.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
                if (p.size >= 2) { parts = p; break }
            }
            if (parts == null) {
                if (headerWords.containsMatchIn(line) && pairs.isEmpty()) continue
                unpaired += line
            } else {
                if (headerWords.containsMatchIn(parts[0]) && parts.size == 2 && parts[1].any { it.isDigit() }) continue
                if (isJunk(parts[0]) || isJunk(parts[1])) continue
                pairs += Pair(parts[0], parts[1], parts.drop(2).joinToString(" "))
            }
        }
        return Result(orient(pairs), unpaired)
    }

    /** Översättningen (svenskan) ska ligga till höger. Gissa vilken sida som är svensk. */
    fun orient(pairs: List<Pair>): List<Pair> {
        if (pairs.isEmpty()) return pairs
        val left = pairs.sumOf { swedishScore(it.term) }
        val right = pairs.sumOf { swedishScore(it.translation) }
        return if (left > right) pairs.map { it.copy(term = it.translation, translation = it.term) } else pairs
    }

    private val swedishWords = setOf("en", "ett", "att", "och", "i", "på", "med", "som", "är", "för", "av", "till", "det", "den", "inte", "jag", "du", "vi", "de")

    private fun swedishScore(s: String): Int {
        val lower = s.lowercase()
        var score = lower.count { it == 'å' || it == 'ä' || it == 'ö' } * 2
        score += lower.split(Regex("\\W+")).count { it in swedishWords }
        if (lower.startsWith("to ") || lower.startsWith("the ")) score -= 2
        if (Regex("^(le|la|les|un|une|des|du|l'|l’)\\b").containsMatchIn(lower)) score -= 3
        score -= lower.count { it in "éèêàâçùûôîïëœ" } * 2
        return score
    }

    /** Ord och översättning hamnade på varannan rad. */
    fun pairAlternating(lines: List<String>): List<Pair> =
        orient(lines.chunked(2).filter { it.size == 2 }.map { Pair(it[0], it[1]) })

    /** Först alla ord, sedan alla översättningar (två kolumner lästa efter varandra). */
    fun pairHalves(lines: List<String>): List<Pair> {
        val n = lines.size / 2
        return orient((0 until n).map { Pair(lines[it], lines[it + n]) })
    }
}
