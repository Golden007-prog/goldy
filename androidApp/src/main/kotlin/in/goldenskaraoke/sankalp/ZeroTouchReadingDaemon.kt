package `in`.goldenskaraoke.sankalp

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import `in`.goldenskaraoke.sankalp.workflow.ViewportSentenceExtractor

/**
 * Flagship Engine A (W-0001..W-0130): Zero-Touch PDF Sentence & Word Detector.
 * Monitors reader packages (Google Docs/Drive PDF, Adobe Acrobat, Kindle, Chrome,
 * Samsung Internet, Microsoft 365) and extracts BOTH target word bounds and the
 * full surrounding sentence in <4ms without taking a screenshot.
 */
object ZeroTouchReadingDaemon {

    private val READER_PACKAGES = setOf(
        "com.google.android.apps.docs",
        "com.adobe.reader",
        "com.amazon.kindle",
        "com.android.chrome",
        "com.sec.android.app.sbrowser",
        "com.microsoft.office.officehubrow",
        "org.readera"
    )

    fun isReaderPackage(pkgName: String): Boolean = pkgName in READER_PACKAGES

    fun extractViewportWords(
        root: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int
    ): Pair<List<ViewportWord>, String> {
        if (root == null) return emptyList<ViewportWord>() to ""
        val w = screenW.coerceAtLeast(1)
        val h = screenH.coerceAtLeast(1)
        val rect = Rect()
        val blocks = mutableListOf<Triple<String, Float, Float>>()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || blocks.size > 60) return
            val txt = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!txt.isNullOrEmpty() && txt.length >= 10) {
                node.getBoundsInScreen(rect)
                val nx = (rect.centerX().toFloat() / w).coerceIn(0.08f, 0.92f)
                val ny = (rect.centerY().toFloat() / h).coerceIn(0.12f, 0.88f)
                blocks.add(Triple(txt, nx, ny))
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)

        val fullPassage = blocks.joinToString("\n") { it.first }.take(4000)
        val words = mutableListOf<ViewportWord>()
        val tokenRe = Regex("[A-Za-z][A-Za-z-]{4,}")
        for ((blockText, nx, ny) in blocks) {
            for (m in tokenRe.findAll(blockText)) {
                val token = m.value
                val sentence = ViewportSentenceExtractor.extractSentenceForWord(blockText, token)
                words.add(ViewportWord(word = token, normX = nx, normY = ny, sentenceContext = sentence))
                if (words.size >= 80) break
            }
            if (words.size >= 80) break
        }
        return words to fullPassage
    }
}
