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
import `in`.goldenskaraoke.sankalp.platform.GooglePkce
import `in`.goldenskaraoke.sankalp.platform.Renewal
import kotlinx.datetime.Clock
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Only a successful verification response can supply the account identity. */
internal object EmailSignIn {
    private val emailPattern = Regex("""[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+""")
    private val userId = Regex("""[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}""", RegexOption.IGNORE_CASE)
    fun validEmail(email: String) = email.length in 5..254 && email.none { it.isISOControl() } &&
        emailPattern.matches(email) && !email.startsWith('.') && ".@" !in email && ".." !in email
    fun validCode(code: String) = code.length in 6..10 && code.all { it in '0'..'9' }

    fun request(email: String) = buildJsonObject {
        put("email", email)
        put("create_user", true)
    }

    fun verification(email: String, code: String) = buildJsonObject {
        put("type", "email")
        put("email", email)
        put("token", code)
    }

    private fun JsonObject.string(key: String) =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    fun session(status: Int, body: String, expectedEmail: String): AuthSessionResult? {
        if (status !in 200..299 || !validEmail(expectedEmail)) return null
        val data = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        if ("error" in data || "error_code" in data) return null
        val user = data["user"] as? JsonObject ?: return null
        val id = user.string("id")
        val email = user.string("email")
        val token = data.string("access_token")
        if (!userId.matches(id) || !email.equals(expectedEmail, ignoreCase = true) ||
            user.string("email_confirmed_at").isBlank() || token.isBlank() || token.any { it.isWhitespace() || it.isISOControl() }
        ) return null
        val metadata = user["user_metadata"] as? JsonObject
        return AuthSessionResult(
            ok = true, access_token = token, refresh_token = data.string("refresh_token"),
            userId = id, email = email, fullName = metadata?.string("full_name").orEmpty(),
            avatarUrl = metadata?.string("avatar_url").orEmpty()
        )
    }

    fun error(status: Int, verifying: Boolean): String = when {
        status == 429 -> "Please wait a minute before trying again."
        verifying && status in 400..499 -> "That code didn’t work. Try the latest code or request another."
        else -> "Email sign-in is unavailable right now. Try again or use Google."
    }
}

/**
 * Consumer-facing Supabase + Sarvam API client for Goldy v3.0.
 * Zero master keys in binary; all AI & JWT session calls route through `skydive-router` v3.
 */
// Deliberately has no generated toString. Discard after one credential exchange.
class GoogleAssertion(val idToken: String, val nonce: String)

class ConsumerRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    internal val client = HttpClient {
        followRedirects = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 45_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 45_000
        }
    }

    var accessToken: String? = null
    var currentUserId: String? = null

    internal suspend fun draftGoal(bridge: `in`.goldenskaraoke.sankalp.platform.PlatformBridge,
                                   owner: String, text: String, locale: String,
                                   preferred: `in`.goldenskaraoke.sankalp.brain.GoalArea?): GoalReply =
        GoalStarterApi.request(client, bridge, owner, text, locale, preferred)

    fun close() = client.close()

    private fun routerUrl() = "${SankalpConfig.SUPABASE_URL}/functions/v1/skydive-router"
    private fun authHeaderValue() = "Bearer ${accessToken ?: SankalpConfig.SUPABASE_REALTIME_JWT}"

    suspend fun signInWithGoogleIdTokenV3(assertion: GoogleAssertion): Pair<AuthSessionResult, UserOnboardingProfile?> {
        return try {
            val response = client.post(routerUrl()) {
                header(HttpHeaders.Authorization, "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "google_auth_session")
                    put("idToken", assertion.idToken)
                    put("nonce", assertion.nonce)
                }.toString())
            }
            val body = response.bodyAsText()
            currentCoroutineContext().ensureActive()
            if (response.status.value in 200..299) parseAuthAndProfile(body)
            else AuthSessionResult(ok = false) to null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AuthSessionResult(ok = false) to null
        }
    }

    internal suspend fun exchangeGoogle(grant: GooglePkce.Exchange): Pair<AuthSessionResult, UserOnboardingProfile?> {
        fun failure() = AuthSessionResult(ok = false) to null
        return try {
            val response = client.post("${SankalpConfig.SUPABASE_URL}/auth/v1/token?grant_type=pkce") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(HostedGoogle.body(grant).toString())
            }
            val account = HostedGoogle.session(response.status.value, response.bodyAsText(),
                Clock.System.now().epochSeconds) ?: return failure()
            // An unreadable profile must not overwrite an existing account with new onboarding.
            val profile = loadProfile(account.access_token, account.userId)?.copy(email = account.email)
            currentCoroutineContext().ensureActive()
            account to profile
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure()
        }
    }

    /** Called only from an explicit send or resend action. A successful send is not a session. */
    suspend fun requestEmailCode(email: String): String? {
        if (!EmailSignIn.validEmail(email)) return "Enter a valid email address."
        return try {
            val response = client.post("${SankalpConfig.SUPABASE_URL}/auth/v1/otp") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(EmailSignIn.request(email).toString())
            }
            if (response.status.value in 200..299) null else EmailSignIn.error(response.status.value, false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "Couldn’t request a code. Check your connection and try again."
        }
    }

    suspend fun verifyEmailCode(email: String, code: String): Pair<AuthSessionResult, UserOnboardingProfile?> {
        fun failure(message: String) = AuthSessionResult(ok = false, error = message) to null
        if (!EmailSignIn.validEmail(email) || !EmailSignIn.validCode(code)) return failure("Check your email and code.")
        return try {
            val response = client.post("${SankalpConfig.SUPABASE_URL}/auth/v1/verify") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(EmailSignIn.verification(email, code).toString())
            }
            val account = EmailSignIn.session(response.status.value, response.bodyAsText(), email)
                ?: return failure(EmailSignIn.error(response.status.value, true))
            // An unavailable profile is not an empty profile. Do not overwrite existing onboarding.
            val profile = loadProfile(account.access_token, account.userId)?.copy(email = account.email)
            currentCoroutineContext().ensureActive()
            accessToken = account.access_token
            currentUserId = account.userId
            account to profile
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure("Couldn’t finish signing in. Check your connection and request a new code.")
        }
    }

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
        if (!res.ok || "error" in obj || !EmailSignIn.validEmail(res.email) ||
            !Renewal.validValue(res.refresh_token) ||
            Renewal.status(res.access_token, res.userId, Clock.System.now().epochSeconds) !in
                setOf(Renewal.Status.CURRENT, Renewal.Status.EXPIRING)
        ) return AuthSessionResult(ok = false) to null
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
        if (profile != null && profile.userId != res.userId) return AuthSessionResult(ok = false) to null
        return res to profile?.copy(email = res.email)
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
        return runCatching { loadProfile(tok, uid) }.getOrNull()
    }

    private suspend fun loadProfile(tok: String, uid: String): UserOnboardingProfile? {
        val response = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/user_onboarding_profiles?user_id=eq.$uid&limit=1") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            header(HttpHeaders.Authorization, "Bearer $tok")
        }
        check(response.status.value in 200..299)
        val arr = json.parseToJsonElement(response.bodyAsText()) as JsonArray
        val profEl = arr.firstOrNull()?.jsonObject ?: return null
        check(profEl["user_id"]?.jsonPrimitive?.content == uid)
        return UserOnboardingProfile(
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
        pace: Float = 1.0f,
        autoLanguage: Boolean = false,
        previousTurn: JsonObject? = null
    ): AssistantChatResult = runCatching {
        val raw = client.post(routerUrl()) {
            header(HttpHeaders.Authorization, authHeaderValue())
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("action", "assistant_chat")
                put("autoLanguage", autoLanguage)
                previousTurn?.let { put("previousTurn", it) }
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
        json.decodeFromString(AssistantChatResult.serializer(), raw).also {
            require(it.replyText.isNotBlank() && it.replyText.length <= 4500)
        }
    }.getOrElse {
        if (it is CancellationException) throw it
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
        token: String,
        current: () -> Boolean,
        wavBytes: ByteArray,
        voiceName: String,
        language: String,
        previewText: String = ""
    ): VoiceCloneCreateResult {
        return runCatching {
            check(token.isNotBlank() && current())
            val b64 = bytesToBase64(wavBytes)
            val raw = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", "create_voice_clone")
                    put("audioBase64", b64)
                    put("voiceName", voiceName)
                    put("language", language)
                    if (previewText.isNotBlank()) put("previewText", previewText)
                }.toString())
                check(current())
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
            if (it is CancellationException) throw it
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
            val meaning = obj["simpleMeaningNative"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            require(meaning.isNotEmpty())
            val words = obj["keyWords"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val audio = obj["audioBase64"]?.jsonPrimitive?.contentOrNull?.takeIf { it.length >= 100 }
            Triple(meaning, words, audio)
        }.getOrElse {
            if (it is CancellationException) throw it
            Triple("Could not explain right now. Please try again.", "", null)
        }
    }

    suspend fun transcribeVoiceWav(
        wavBytes: ByteArray,
        locale: String,
        strictLanguage: Boolean = true,
        current: () -> Boolean
    ): String {
        if (wavBytes.size < 1600 || !current()) return ""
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
                // Recheck after encoding, immediately before Ktor submits the request.
                check(current())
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
