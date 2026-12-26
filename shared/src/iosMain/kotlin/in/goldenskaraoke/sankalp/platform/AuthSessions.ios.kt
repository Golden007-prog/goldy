package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.model.AuthSessionResult

/** Preserve iOS access-token behaviour. Never put a refresh credential in NSUserDefaults. */
actual object AuthSessions {
    actual fun install(bridge: PlatformBridge, auth: AuthSessionResult) {
        if (!auth.ok || auth.userId.isBlank() || auth.access_token.isBlank()) return
        bridge.setLocalPref("auth_access_token", auth.access_token)
        bridge.setLocalPref("auth_user_id", auth.userId)
        bridge.setLocalPref("auth_email", auth.email)
    }

    actual fun clear(bridge: PlatformBridge) {
        bridge.setLocalPref("auth_access_token", "")
        bridge.setLocalPref("auth_user_id", "")
        bridge.setLocalPref("auth_email", "")
    }

    actual suspend fun accessToken(bridge: PlatformBridge, owner: String): String? =
        bridge.getLocalPref("auth_access_token").takeIf {
            it.isNotBlank() && owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id")
        }
}
