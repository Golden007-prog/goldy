package `in`.goldenskaraoke.sankalp

import android.content.Context
import androidx.annotation.Keep
import org.json.JSONObject
import java.util.TimeZone

/** Platform adapter. The command protocol never accepts an externally supplied voice verdict. */
@Keep
internal object GoldyRust {
    init { System.loadLibrary("goldy_ffi") }
    @Keep fun interface Encoder { fun encode(samples: FloatArray): FloatArray? }
    external fun dispatch(raw: String): String?
    external fun resetStream()
    external fun patterns(wake: String, stop: String): Boolean
    external fun matches(pattern: String, wav: ByteArray): Boolean
    external fun readFrame(block: ShortArray, count: Int, atMs: Long, flags: Int, metadata: LongArray): ByteArray?
    external fun resolveCursor(raw: String): String?
    external fun enrollVoice(wav: ByteArray, encoder: Encoder): FloatArray?
    external fun checkVoice(
        wav: ByteArray, print: String, pair: String, mode: Int, overlap: Boolean, encoder: Encoder
    ): Int

    private fun run(body: JSONObject): Any? {
        val raw = dispatch(body.toString()) ?: return null
        val response = JSONObject(raw)
        return if (response.optBoolean("ok")) response.opt("result") else null
    }

    fun preflight(text: String): String = runCatching {
        run(JSONObject().put("op", "preflight").put("text", text)) as? String
    }.getOrNull() ?: "blocked"

    /** Rust's offline answers are text only. Existing platform adapters own all device effects
     * and account writes, including migration of already saved preferences. */
    fun answer(context: Context, text: String): String? {
        val owner = ReminderReceiver.currentOwner(context) ?: return null
        val now = System.currentTimeMillis()
        val locale = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString("active_voice_locale", "en-IN") ?: "en-IN"
        val request = JSONObject().put("op", "local").put("text", text).put("locale", locale)
            .put("now_ms", now).put("offset_minutes", TimeZone.getDefault().getOffset(now) / 60_000)
        val reply = run(request) as? JSONObject ?: return null
        if (owner != ReminderReceiver.currentOwner(context) || reply.optString("decision") != "allow") return null
        return (reply.opt("answer") as? String)?.takeIf { it.isNotBlank() && !it.startsWith("__") }
    }
}
