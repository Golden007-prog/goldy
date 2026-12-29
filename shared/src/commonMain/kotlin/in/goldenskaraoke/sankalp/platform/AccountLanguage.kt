package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.ParticularLanguageOption

/** The profile stores a speech locale. A more specific accent belongs only to this account. */
internal object AccountLanguage {
    fun optionKey(owner: String) = "voice_language:$owner:option"
    fun lockKey(owner: String) = "voice_language:$owner:locked"

    fun resolve(owner: String, locale: String, get: (String) -> String): ParticularLanguageOption {
        val desired = LanguageAndVoiceCatalog.findLanguage(locale.ifBlank { "en-IN" })
        if (owner.isBlank()) return desired
        val saved = get(optionKey(owner))
        return LanguageAndVoiceCatalog.ALL_LANGUAGES.firstOrNull {
            it.id == saved && it.sttCode == desired.sttCode &&
                (locale == desired.sttCode || desired.id == it.id)
        } ?: desired
    }

    fun apply(bridge: PlatformBridge, owner: String, language: ParticularLanguageOption, locked: Boolean) {
        if (owner.isBlank() || owner != bridge.getLocalPref("auth_user_id")) return
        bridge.setLocalPref(optionKey(owner), language.id)
        bridge.setLocalPref(lockKey(owner), locked.toString())
        bridge.setLocalPref("selected_lang_option_id", language.id)
        bridge.setLocalPref("selected_dialect_label", language.englishName)
        bridge.setActiveVoiceLocale(language.sttCode, locked)
    }
}
