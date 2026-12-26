package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal data class ReviewedPage(val jpeg: ByteArray, val preview: Bitmap, val owner: String)
internal data class PhotoResult(
    val text: String, val partial: Boolean = false, val speech: String? = null, val answered: Boolean = false
)

/** A single request for a live frame the user explicitly approved. No retries or redirects. */
internal class BookPageReader {
    @Volatile private var connection: HttpURLConnection? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        connection?.let { conn -> Thread { runCatching { conn.disconnect() } }.start() }
    }

    suspend fun read(
        context: Context, page: ReviewedPage, book: Boolean, english: Boolean, question: String, locale: String,
        sameView: () -> Boolean
    ): PhotoResult {
        val unavailable = PhotoResult("Couldn’t read this view. Check your connection and try again.")
        val signIn = PhotoResult("Sign in again to share your view.")
        val changed = PhotoResult("The view changed. Ask again when you’re ready.")
        var outgoing: ByteArray? = null
        return try {
            if (cancelled || ReminderReceiver.currentOwner(context) != page.owner) return signIn
            val bearer = AuthSessions.accessTokenBlocking(context, page.owner) ?: return signIn
            val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            suspend fun approved() = withContext(Dispatchers.Main.immediate) {
                !cancelled && bearer.isNotBlank() && page.owner == ReminderReceiver.currentOwner(context) &&
                    prefs.getString("auth_access_token", null) == bearer && sameView()
            }
            if (!approved()) return changed
            val endpoint = if (book) "book-page-reader" else "media-doc-worker"
            val payload = if (book) page.jpeg else buildJsonObject {
                put("action", "camera_product_howto")
                val image = productJpeg(page)
                try {
                    put("imageDataUri", "data:image/jpeg;base64," + Base64.encodeToString(image, Base64.NO_WRAP))
                } finally { image.fill(0) }
                put("userQuestion", question.take(400))
                put("locale", locale)
            }.toString().toByteArray().also { outgoing = it }
            val conn = URL(SankalpConfig.SUPABASE_URL + "/functions/v1/" + endpoint)
                .openConnection() as HttpURLConnection
            connection = conn
            conn.apply {
                connectTimeout = 8_000
                readTimeout = 45_000
                requestMethod = "POST"
                instanceFollowRedirects = false
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payload.size)
                setRequestProperty("Authorization", "Bearer $bearer")
                setRequestProperty("Content-Type", if (book) "image/jpeg" else "application/json")
                if (book) {
                    setRequestProperty("X-Goldy-Consent", "reviewed-public-book-page-v1")
                    setRequestProperty("X-Page-Language", if (english) "en-IN" else "indic")
                }
            }
            if (!approved()) return changed
            conn.outputStream.use {
                // TLS setup and a token refresh can outlive the original foreground window.
                if (!approved() || cancelled) return changed
                it.write(payload)
                payload.fill(0)
            }
            when (conn.responseCode) {
                401 -> return signIn
                422 -> return PhotoResult("Use a clear view. Leave out IDs and payment details.")
                504 -> return PhotoResult("This took too long. Try again with a clearer view.")
                200 -> Unit
                else -> return unavailable
            }
            val limit = if (book) 80_000 else 6_000_000
            val raw = conn.inputStream.bufferedReader().use { reader ->
                val buf = CharArray(4096)
                buildString {
                    while (true) {
                        val n = reader.read(buf)
                        if (n < 0) break
                        check(!cancelled && length + n <= limit)
                        append(buf, 0, n)
                    }
                }
            }
            val obj = Json.parseToJsonElement(raw).jsonObject
            val text = obj[if (book) "text" else "explanation"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (text.isBlank() || cancelled || page.owner != ReminderReceiver.currentOwner(context)) return unavailable
            if (!book && obj["ok"]?.jsonPrimitive?.booleanOrNull != true) return unavailable
            if (CommandSafety.redactOtp(text).second) return PhotoResult("This view may contain a private code.")
            if (book) PhotoResult(text.take(12_000), obj["partial"]?.jsonPrimitive?.booleanOrNull == true)
            else PhotoResult(
                cleanMarkdownForDisplay(text.take(12_000)),
                speech = obj["audioBase64"]?.jsonPrimitive?.contentOrNull,
                answered = true
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            unavailable
        } finally {
            outgoing?.fill(0)
            runCatching { connection?.disconnect() }
            connection = null
        }
    }

    // Product identification needs fewer pixels than book OCR. Keep the spoken answer responsive.
    private fun productJpeg(page: ReviewedPage): ByteArray {
        val source = page.preview
        val scale = 1024f / maxOf(source.width, source.height)
        if (scale >= 1f) return page.jpeg
        val small = Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true)
        return try {
            val output = ByteArrayOutputStream()
            check(small.compress(Bitmap.CompressFormat.JPEG, 78, output))
            output.toByteArray()
        } finally {
            if (small !== source) small.recycle()
        }
    }

    private fun cleanMarkdownForDisplay(raw: String): String {
        return raw.lines().joinToString("\n") { line ->
            val stripped = line.replace("**", "").replace("__", "")
                .replace(Regex("^#{1,6}\\s*"), "").trimEnd()
            if (stripped.startsWith("* ") || stripped.startsWith("- ")) "• " + stripped.drop(2)
            else stripped
        }.replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
