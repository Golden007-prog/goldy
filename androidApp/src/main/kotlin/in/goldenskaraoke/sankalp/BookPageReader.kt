package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.ui.GoldyMonochromePalette
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

internal data class ReviewedPage(val jpeg: ByteArray, val preview: Bitmap, val owner: String)
internal data class BookPageResult(val text: String, val partial: Boolean = false)

/** A separate request per confirmed page. Neither photo nor result is persisted. */
internal class BookPageReader {
    @Volatile private var connection: HttpURLConnection? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        connection?.let { conn -> Thread { runCatching { conn.disconnect() } }.start() }
    }

    fun read(context: Context, page: ReviewedPage, english: Boolean): BookPageResult {
        val unavailable = BookPageResult("Couldn’t read this page. Check your connection and try again.")
        val signIn = BookPageResult("Sign in again to read a book page.")
        val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val bearer = prefs.getString("auth_access_token", "").orEmpty()
        if (bearer.isBlank() || ReminderReceiver.currentOwner(context) != page.owner) return signIn
        return try {
            val conn = URL(SankalpConfig.SUPABASE_URL + "/functions/v1/book-page-reader")
                .openConnection() as HttpURLConnection
            connection = conn
            conn.apply {
                connectTimeout = 8_000
                readTimeout = 45_000
                requestMethod = "POST"
                instanceFollowRedirects = false
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(page.jpeg.size)
                setRequestProperty("Authorization", "Bearer $bearer")
                setRequestProperty("Content-Type", "image/jpeg")
                setRequestProperty("X-Goldy-Consent", "reviewed-public-book-page-v1")
                setRequestProperty("X-Page-Language", if (english) "en-IN" else "indic")
            }
            if (cancelled || ReminderReceiver.currentOwner(context) != page.owner) return signIn
            conn.outputStream.use { it.write(page.jpeg) }
            when (conn.responseCode) {
                401 -> return signIn
                422 -> return BookPageResult("Use a clear, non-private printed page. Leave out IDs and payment details.")
                504 -> return BookPageResult("The page took too long to read. Try one page with less text.")
                200 -> Unit
                else -> return unavailable
            }
            val raw = conn.inputStream.bufferedReader().use { reader ->
                val buf = CharArray(4096)
                buildString {
                    while (true) {
                        val n = reader.read(buf)
                        if (n < 0) break
                        check(!cancelled && length + n <= 80_000)
                        append(buf, 0, n)
                    }
                }
            }
            val obj = Json.parseToJsonElement(raw).jsonObject
            val text = obj["text"]?.jsonPrimitive?.content?.take(12_000).orEmpty()
            if (text.isBlank() || cancelled || page.owner != ReminderReceiver.currentOwner(context)) return unavailable
            BookPageResult(text, obj["partial"]?.jsonPrimitive?.booleanOrNull == true)
        } catch (_: Exception) {
            unavailable
        } finally {
            connection?.disconnect()
            connection = null
        }
    }
}

@Composable
internal fun BookPageReview(
    page: ReviewedPage, palette: GoldyMonochromePalette, busy: Boolean, initialEnglish: Boolean,
    discard: () -> Unit, send: (Boolean) -> Unit
) {
    var consent by remember(page) { mutableStateOf(false) }
    var english by remember(page) { mutableStateOf(initialEnglish) }
    Column(
        Modifier.fillMaxSize().background(palette.bg).statusBarsPadding().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Review the page", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Image(page.preview.asImageBitmap(), contentDescription = "Photo to review",
            modifier = Modifier.weight(1f).fillMaxWidth())
        Column(Modifier.heightIn(max = 252.dp).verticalScroll(rememberScrollState())) {
            Text(
                "Goldy sends this photo to Sarvam to read the text. By default, Sarvam keeps the photo and results for 45 days.",
                color = palette.muted, fontSize = 14.sp, lineHeight = 20.sp
            )
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(english, enabled = !busy, role = Role.Checkbox) { english = it },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(english, onCheckedChange = null, colors = CheckboxDefaults.colors(
                    checkedColor = palette.ink, checkmarkColor = palette.onInk, uncheckedColor = palette.muted
                ))
                Text("English text", Modifier.padding(start = 12.dp), color = palette.text, fontSize = 14.sp)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(consent, enabled = !busy, role = Role.Checkbox) { consent = it },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(consent, onCheckedChange = null, colors = CheckboxDefaults.colors(
                    checkedColor = palette.ink, checkmarkColor = palette.onInk, uncheckedColor = palette.muted
                ))
                Text("I can share this book page. It contains no IDs, payment information or private details.",
                    Modifier.padding(start = 12.dp), color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = discard, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(if (busy) "Cancel" else "Retake", color = palette.text)
            }
            Button(onClick = { if (consent && !busy) send(english) }, enabled = consent && !busy,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.ink, contentColor = palette.onInk,
                    disabledContainerColor = palette.subtle, disabledContentColor = palette.muted
                )) { Text(if (busy) "Reading…" else "Send page") }
        }
    }
}
