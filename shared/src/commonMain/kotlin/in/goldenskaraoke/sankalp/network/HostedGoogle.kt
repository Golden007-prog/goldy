package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import `in`.goldenskaraoke.sankalp.platform.GooglePkce
import `in`.goldenskaraoke.sankalp.platform.Renewal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Accept credentials from the HTTPS exchange only. URL parameters and UI text never supply identity. */
internal object HostedGoogle {
    fun body(grant: GooglePkce.Exchange) = buildJsonObject {
        put("auth_code", grant.authCode)
        put("code_verifier", grant.verifier)
    }

    private fun JsonObject.string(key: String) =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    fun session(status: Int, body: String, nowSeconds: Long): AuthSessionResult? {
        if (status !in 200..299 || body.length !in 1..65_536) return null
        val response = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val user = response["user"] as? JsonObject ?: return null
        val metadata = user["app_metadata"] as? JsonObject ?: return null
        // Existing email accounts may also have a linked Google identity.
        if (metadata.string("provider") != "google" &&
            (metadata["providers"] as? JsonArray)?.contains(JsonPrimitive("google")) != true) return null
        val result = EmailSignIn.session(status, body, user.string("email")) ?: return null
        Renewal.parse(body, result.userId, nowSeconds) ?: return null
        return result
    }
}
