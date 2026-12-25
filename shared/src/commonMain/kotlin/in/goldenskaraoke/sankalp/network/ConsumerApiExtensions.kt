package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.model.AdaptiveGymResult
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import `in`.goldenskaraoke.sankalp.model.BufferPostDraftResult
import `in`.goldenskaraoke.sankalp.model.FamilyGreetingDraftResult
import `in`.goldenskaraoke.sankalp.model.RoleGoalNextStepResult
import `in`.goldenskaraoke.sankalp.model.SmartBuyAdviceResult
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.model.VoiceCloneCreateResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Consumer-facing Supabase + Sarvam API client for Goldy v3.0.
 * Zero master keys in binary; all AI & JWT session calls route through `skydive-router` v3.
 */
class ConsumerRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = HttpClient {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 45_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 45_000
        }
    }

    var accessToken: String? = null
    var currentUserId: String? = null

    private fun routerUrl() = "${SankalpConfig.SUPABASE_URL}/functions/v1/skydive-router"
    private fun authHeaderValue() = "Bearer ${accessToken ?: SankalpConfig.SUPABASE_REALTIME_JWT}"

    suspend fun signInWithGoogleIdTokenV3(idToken: String): Pair<AuthSessionResult, UserOnboardingProfile?> =
        runCatching {
            val raw = client.post(routerUrl()) {
                header(HttpHeaders.Authorization, "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "google_auth_session")
                    put("idToken", idToken)
                }.toString())
            }.bodyAsText()
            parseAuthAndProfile(raw)
        }.getOrElse { AuthSessionResult(ok = false, error = it.message) to null }

    suspend fun signInWithGoogleEmailInstant(email: String, fullName: String): Pair<AuthSessionResult, UserOnboardingProfile?> =
        runCatching {
            val raw = client.post(routerUrl()) {
                header(HttpHeaders.Authorization, "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "google_email_instant_session")
                    put("email", email.trim())
                    put("fullName", fullName.trim())
                }.toString())
            }.bodyAsText()
            parseAuthAndProfile(raw)
        }.getOrElse { AuthSessionResult(ok = false, error = it.message) to null }

    private fun parseAuthAndProfile(raw: String): Pair<AuthSessionResult, UserOnboardingProfile?> {
        val obj = json.parseToJsonElement(raw).jsonObject
        val ok = obj["ok"]?.jsonPrimitive?.booleanOrNull == true
        val res = AuthSessionResult(
            ok = ok,
            access_token = obj["access_token"]?.jsonPrimitive?.content.orEmpty(),
            refresh_token = obj["refresh_token"]?.jsonPrimitive?.content.orEmpty(),
            userId = obj["userId"]?.jsonPrimitive?.content.orEmpty(),
            email = obj["email"]?.jsonPrimitive?.content.orEmpty(),
            fullName = obj["fullName"]?.jsonPrimitive?.content.orEmpty(),
            avatarUrl = obj["avatarUrl"]?.jsonPrimitive?.content.orEmpty(),
            error = obj["error"]?.jsonPrimitive?.content
        )
        if (res.ok && res.access_token.isNotBlank()) {
            accessToken = res.access_token
            currentUserId = res.userId
        }
        val profEl = obj["existingProfile"]
        val profile = if (profEl is JsonObject) {
            UserOnboardingProfile(
                userId = profEl["user_id"]?.jsonPrimitive?.content.orEmpty(),
                email = profEl["email"]?.jsonPrimitive?.content.orEmpty(),
                fullName = profEl["full_name"]?.jsonPrimitive?.content.orEmpty(),
                gender = profEl["gender"]?.jsonPrimitive?.content ?: "Prefer not to say",
                birthDate = profEl["birth_date"]?.jsonPrimitive?.content ?: "2000-01-01",
                ageYears = profEl["age_years"]?.jsonPrimitive?.intOrNull ?: 26,
                preferredLocale = profEl["preferred_locale"]?.jsonPrimitive?.content ?: "en-IN",
                roleAmbition = profEl["role_ambition"]?.jsonPrimitive?.content ?: "AI & ML",
                scheduleStyle = profEl["schedule_style"]?.jsonPrimitive?.content ?: "flexible",
                wakeTime = profEl["wake_time"]?.jsonPrimitive?.content ?: "07:00",
                sleepTime = profEl["sleep_time"]?.jsonPrimitive?.content ?: "23:00",
                handsFreeMode = profEl["hands_free_mode"]?.jsonPrimitive?.content ?: "everyday",
                monthlySavingsGoalInr = profEl["monthly_savings_goal_inr"]?.jsonPrimitive?.intOrNull ?: 5000,
                workoutDaysTarget = profEl["workout_days_target"]?.jsonPrimitive?.intOrNull ?: 4,
                onboardingCompleted = profEl["onboarding_completed"]?.jsonPrimitive?.booleanOrNull ?: true
            )
        } else null
        return res to profile
    }

    suspend fun upsertOnboardingProfile(profile: UserOnboardingProfile): Boolean {
        val tok = accessToken ?: return false
        val uid = currentUserId ?: profile.userId
        if (uid.isBlank()) return false
        return runCatching {
            val payload = buildJsonObject {
                put("user_id", uid)
                put("email", profile.email)
                put("full_name", profile.fullName)
                put("gender", profile.gender)
                put("birth_date", profile.birthDate)
                put("age_years", profile.ageYears)
                put("preferred_locale", profile.preferredLocale)
                put("role_ambition", profile.roleAmbition)
                put("schedule_style", profile.scheduleStyle)
                put("wake_time", profile.wakeTime)
                put("sleep_time", profile.sleepTime)
                put("hands_free_mode", profile.handsFreeMode)
                put("monthly_savings_goal_inr", profile.monthlySavingsGoalInr)
                put("workout_days_target", profile.workoutDaysTarget)
                put("onboarding_completed", true)
            }
            val res = client.post("${SankalpConfig.SUPABASE_URL}/rest/v1/user_onboarding_profiles") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                header(HttpHeaders.Authorization, "Bearer $tok")
                header("Prefer", "resolution=merge-duplicates")
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            res.status.value in 200..299
        }.getOrDefault(false)
    }

    suspend fun fetchProfileFromCloud(): UserOnboardingProfile? {
        val tok = accessToken ?: return null
        val uid = currentUserId ?: return null
        return runCatching {
            val raw = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/user_onboarding_profiles?user_id=eq.$uid&limit=1") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                header(HttpHeaders.Authorization, "Bearer $tok")
            }.bodyAsText()
            val arr = json.parseToJsonElement(raw) as? JsonArray ?: return null
            val profEl = arr.firstOrNull()?.jsonObject ?: return null
            UserOnboardingProfile(
                userId = profEl["user_id"]?.jsonPrimitive?.content.orEmpty(),
                email = profEl["email"]?.jsonPrimitive?.content.orEmpty(),
                fullName = profEl["full_name"]?.jsonPrimitive?.content.orEmpty(),
                gender = profEl["gender"]?.jsonPrimitive?.content ?: "Prefer not to say",
                birthDate = profEl["birth_date"]?.jsonPrimitive?.content ?: "2000-01-01",
                ageYears = profEl["age_years"]?.jsonPrimitive?.intOrNull ?: 26,
                preferredLocale = profEl["preferred_locale"]?.jsonPrimitive?.content ?: "en-IN",
                roleAmbition = profEl["role_ambition"]?.jsonPrimitive?.content ?: "AI & ML",
                scheduleStyle = profEl["schedule_style"]?.jsonPrimitive?.content ?: "flexible",
                wakeTime = profEl["wake_time"]?.jsonPrimitive?.content ?: "07:00",
                sleepTime = profEl["sleep_time"]?.jsonPrimitive?.content ?: "23:00",
                handsFreeMode = profEl["hands_free_mode"]?.jsonPrimitive?.content ?: "everyday",
                monthlySavingsGoalInr = profEl["monthly_savings_goal_inr"]?.jsonPrimitive?.intOrNull ?: 5000,
                workoutDaysTarget = profEl["workout_days_target"]?.jsonPrimitive?.intOrNull ?: 4,
                onboardingCompleted = profEl["onboarding_completed"]?.jsonPrimitive?.booleanOrNull ?: true
            )
        }.getOrNull()
    }

    suspend fun askGoldyAssistant(
        userQuery: String,
        profileContext: String,
        screenText: String,
        locale: String,
        wantTts: Boolean = true,
        dialectLabel: String = "",
        speakerId: String = "",
        ttsModel: String = "",
        voiceId: String = "",
        refAudioBase64: String = "",
        pace: Float = 1.0f
    ): AssistantChatResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "assistant_chat")
                put("userQuery", userQuery)
                put("profileContext", profileContext)
                put("screenText", screenText)
                put("locale", locale)
                put("wantTts", wantTts)
                if (dialectLabel.isNotBlank()) put("dialectLabel", dialectLabel)
                if (speakerId.isNotBlank()) put("speakerId", speakerId)
                if (ttsModel.isNotBlank()) put("ttsModel", ttsModel)
                if (voiceId.isNotBlank()) put("voiceId", voiceId)
                if (refAudioBase64.isNotBlank()) put("refAudioBase64", refAudioBase64)
                put("pace", pace.toDouble())
            }.toString())
        }.bodyAsText()
        json.decodeFromString(AssistantChatResult.serializer(), raw)
    }.getOrElse {
        AssistantChatResult(
            ok = false,
            replyText = "I could not reach the voice service right now. Please try again in a moment."
        )
    }

    suspend fun analyzeSmartBuy(
        itemName: String,
        onlinePriceInr: Int,
        platformName: String,
        monthlySavingsGoal: Int,
        locale: String
    ): SmartBuyAdviceResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "smart_buy_advisor")
                put("itemName", itemName)
                put("onlinePriceInr", onlinePriceInr)
                put("platformName", platformName)
                put("monthlySavingsGoal", monthlySavingsGoal)
                put("locale", locale)
            }.toString())
        }.bodyAsText()
        json.decodeFromString(SmartBuyAdviceResult.serializer(), raw)
    }.getOrElse {
        SmartBuyAdviceResult(ok = false, verdictBadge = "Wait 24 Hours", verdictReason = "Check your local market price before paying online.")
    }

    suspend fun getAdaptiveGymPlan(
        missedToday: Boolean,
        availableMinutes: Int,
        upcomingEventsSummary: String,
        roleAmbition: String,
        locale: String
    ): AdaptiveGymResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "adaptive_gym_coach")
                put("missedToday", missedToday)
                put("availableMinutes", availableMinutes)
                put("upcomingEvents", upcomingEventsSummary)
                put("roleAmbition", roleAmbition)
                put("locale", locale)
            }.toString())
        }.bodyAsText()
        json.decodeFromString(AdaptiveGymResult.serializer(), raw)
    }.getOrElse {
        AdaptiveGymResult(
            ok = false,
            planTitle = "$availableMinutes-Min Flexible Comeback",
            guiltFreeNote = "Missing a day is completely fine — start smoothly whenever ready.",
            exercises = listOf("5 min mobility warm-up", "3 x 12 Squats", "3 x 10 Push-ups", "3 x 30s Plank")
        )
    }

    suspend fun getRoleGoalNextAction(
        roleAmbition: String,
        specificGoal: String,
        currentTasks: String,
        locale: String
    ): RoleGoalNextStepResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "role_goal_next_action")
                put("roleAmbition", roleAmbition)
                put("specificGoal", specificGoal)
                put("currentTasks", currentTasks)
                put("locale", locale)
            }.toString())
        }.bodyAsText()
        json.decodeFromString(RoleGoalNextStepResult.serializer(), raw)
    }.getOrElse {
        RoleGoalNextStepResult(
            ok = false,
            immediateNextStep = "Start 20 focused minutes on your top task right now.",
            whyRoleModelsDoThis = "Consistent small steps beat waiting for a perfect mood."
        )
    }

    suspend fun composeFamilyGreeting(
        contactName: String,
        relation: String,
        occasion: String,
        targetLocale: String
    ): FamilyGreetingDraftResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "compose_family_greeting")
                put("contactName", contactName)
                put("relation", relation)
                put("occasion", occasion)
                put("targetLocale", targetLocale)
            }.toString())
        }.bodyAsText()
        json.decodeFromString(FamilyGreetingDraftResult.serializer(), raw)
    }.getOrElse {
        FamilyGreetingDraftResult(
            ok = false,
            messageText = "Thinking of you today, $contactName! Hope you are doing well — will call you soon."
        )
    }

    suspend fun composeBufferPost(
        rawIdea: String,
        platforms: String,
        roleAmbition: String,
        locale: String
    ): BufferPostDraftResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "compose_buffer_post")
                put("rawIdea", rawIdea)
                put("platforms", platforms)
                put("roleAmbition", roleAmbition)
                put("locale", locale)
            }.toString())
        }.bodyAsText()
        json.decodeFromString(BufferPostDraftResult.serializer(), raw)
    }.getOrElse {
        BufferPostDraftResult(ok = false, polishedContent = rawIdea, shortXVersion = rawIdea.take(240))
    }

    suspend fun syncFamilyContactToCloud(name: String, relation: String, phone: String, locale: String, birthdayMmDd: String) {
        val tok = accessToken ?: return
        val uid = currentUserId ?: return
        runCatching {
            client.post("${SankalpConfig.SUPABASE_URL}/rest/v1/family_circle_contacts") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                header(HttpHeaders.Authorization, "Bearer $tok")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("user_id", uid)
                    put("name", name)
                    put("relation", relation)
                    put("phone", phone)
                    put("preferred_locale", locale)
                    put("birthday_mmdd", birthdayMmDd)
                }.toString())
            }
        }
    }

    suspend fun createSarvamVoiceClone(
        wavBytes: ByteArray,
        voiceName: String,
        language: String,
        previewText: String = ""
    ): VoiceCloneCreateResult {
        return runCatching {
            val b64 = bytesToBase64(wavBytes)
            val raw = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker") {
                header(HttpHeaders.Authorization, authHeaderValue())
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "create_voice_clone")
                    put("audioBase64", b64)
                    put("voiceName", voiceName)
                    put("language", language)
                    if (previewText.isNotBlank()) put("previewText", previewText)
                }.toString())
            }.bodyAsText()
            val obj = json.parseToJsonElement(raw).jsonObject
            VoiceCloneCreateResult(
                ok = obj["ok"]?.jsonPrimitive?.booleanOrNull == true,
                voiceId = obj["voiceId"]?.jsonPrimitive?.content.orEmpty(),
                previewAudioBase64 = obj["previewAudioBase64"]?.jsonPrimitive?.content?.takeIf { it.length > 100 && it != "null" },
                usedClonedVoice = obj["usedClonedVoice"]?.jsonPrimitive?.booleanOrNull == true,
                useRefFallback = obj["useRefAudioFallback"]?.jsonPrimitive?.booleanOrNull == true,
                note = obj["note"]?.jsonPrimitive?.content.orEmpty()
            )
        }.getOrElse {
            VoiceCloneCreateResult(ok = false, note = "Network issue while cloning voice — please try again.")
        }
    }

    suspend fun explainKindleSentence(
        spokenUtterance: String,
        viewportParagraph: String,
        locale: String,
        speakerId: String = "",
        ttsModel: String = "",
        voiceId: String = "",
        refAudioBase64: String = "",
        pace: Float = 1.0f
    ): Triple<String, String, String?> {
        return runCatching {
            val raw = client.post(routerUrl()) {
                header(HttpHeaders.Authorization, authHeaderValue())
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "kindle_sentence_explain")
                    put("spokenUtterance", spokenUtterance)
                    put("viewportParagraph", viewportParagraph)
                    put("locale", locale)
                    if (speakerId.isNotBlank()) put("speakerId", speakerId)
                    if (ttsModel.isNotBlank()) put("ttsModel", ttsModel)
                    if (voiceId.isNotBlank()) put("voiceId", voiceId)
                    if (refAudioBase64.isNotBlank()) put("refAudioBase64", refAudioBase64)
                    put("pace", pace.toDouble())
                }.toString())
            }.bodyAsText()
            val obj = json.parseToJsonElement(raw).jsonObject
            val meaning = obj["simpleMeaningNative"]?.jsonPrimitive?.content.orEmpty()
            val words = obj["keyWords"]?.jsonPrimitive?.content.orEmpty()
            val audio = obj["audioBase64"]?.jsonPrimitive?.content
            Triple(meaning, words, audio)
        }.getOrElse { Triple("Could not explain right now. Please try again.", "", null) }
    }

    suspend fun transcribeVoiceWav(
        wavBytes: ByteArray,
        locale: String,
        strictLanguage: Boolean = true
    ): String {
        if (wavBytes.size < 1600) return ""
        return runCatching {
            val raw = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker") {
                header(HttpHeaders.Authorization, authHeaderValue())
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "saaras_transcribe")
                    put("audioBase64", bytesToBase64(wavBytes))
                    put("locale", locale)
                    put("strictLanguage", strictLanguage)
                }.toString())
            }.bodyAsText()
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["transcript"]?.jsonPrimitive?.content?.trim().orEmpty()
        }.getOrDefault("")
    }

    suspend fun speakWithClonedVoice(
        text: String,
        locale: String,
        voiceId: String,
        refAudioBase64: String = "",
        speakerId: String = "",
        ttsModel: String = "",
        pace: Float = 1.0f
    ): Pair<String?, Boolean> {
        return runCatching {
            val raw = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker") {
                header(HttpHeaders.Authorization, authHeaderValue())
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "cloned_voice_speak")
                    put("text", text)
                    put("locale", locale)
                    if (voiceId.isNotBlank()) put("voiceId", voiceId)
                    if (refAudioBase64.isNotBlank()) put("refAudioBase64", refAudioBase64)
                    if (speakerId.isNotBlank()) put("speakerId", speakerId)
                    if (ttsModel.isNotBlank()) put("ttsModel", ttsModel)
                    put("pace", pace.toDouble())
                }.toString())
            }.bodyAsText()
            val obj = json.parseToJsonElement(raw).jsonObject
            val audio = obj["audioBase64"]?.jsonPrimitive?.content?.takeIf { it.length > 100 && it != "null" }
            val usedClone = obj["usedClonedVoice"]?.jsonPrimitive?.booleanOrNull == true
            audio to usedClone
        }.getOrDefault(null to false)
    }
}

/**
 * Pure-Kotlin Base64 encoder (100% commonMain safe across Android JVM + iOS ARM64).
 */
fun bytesToBase64(data: ByteArray): String {
    val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val sb = StringBuilder(((data.size + 2) / 3) * 4)
    var i = 0
    while (i < data.size) {
        val b0 = data[i].toInt() and 0xFF
        val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
        sb.append(chars[(b0 shr 2) and 0x3F])
        sb.append(chars[((b0 shl 4) or (b1 shr 4)) and 0x3F])
        sb.append(if (i + 1 < data.size) chars[((b1 shl 2) or (b2 shr 6)) and 0x3F] else '=')
        sb.append(if (i + 2 < data.size) chars[b2 and 0x3F] else '=')
        i += 3
    }
    return sb.toString()
}
