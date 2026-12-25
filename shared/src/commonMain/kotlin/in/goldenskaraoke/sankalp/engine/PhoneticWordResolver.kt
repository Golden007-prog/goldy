package `in`.goldenskaraoke.sankalp.engine

import kotlin.math.min

data class ViewportWord(
    val word: String,
    val normX: Float,
    val normY: Float,
    val sentenceContext: String
)

data class StumbleMatch(
    val target: ViewportWord,
    val spokenToken: String,
    val skeletonDistance: Double,
    val surfaceDistance: Double
)

/**
 * Chapter 26: Mispronunciation-Aware Vernacular Reading Resolver.
 * Aligns spoken tokens against visible words to detect close phonetic skeletons
 * (<= 0.42) with non-zero surface deviation (>= 0.22).
 */
object PhoneticWordResolver {

    fun phoneticSkeleton(raw: String): String {
        val filtered = buildString {
            for (c in raw.lowercase()) {
                if (c in 'a'..'z' || c.code in 0x0900..0x0D7F) append(c)
            }
        }
        return filtered
            .replace("ph", "f")
            .replace("kn", "n")
            .replace("gn", "n")
            .replace("pn", "n")
            .replace("wr", "r")
            .replace("qu", "kw")
            .replace(Regex("[aeiouy]+"), "a")
            .replace(Regex("(.)\\1+"), "$1")
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return prev[b.length]
    }

    fun detectStumbledViewportWord(
        spokenTranscript: String,
        visibleWords: List<ViewportWord>
    ): StumbleMatch? {
        val spokenTokens = spokenTranscript.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        var best: StumbleMatch? = null
        var worstSurface = 0.0
        for (vw in visibleWords) {
            if (vw.word.length < 4) continue
            val skelV = phoneticSkeleton(vw.word)
            for (st in spokenTokens) {
                val skelS = phoneticSkeleton(st)
                val skelDist = levenshtein(skelV, skelS).toDouble() / maxOf(skelV.length, 1)
                val exactDist = levenshtein(vw.word.lowercase(), st.lowercase()).toDouble() / vw.word.length
                if (skelDist <= 0.42 && exactDist >= 0.22 && exactDist > worstSurface) {
                    worstSurface = exactDist
                    best = StumbleMatch(vw, st, skelDist, exactDist)
                }
            }
        }
        return best
    }
}
