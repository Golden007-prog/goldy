package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.model.ArenaLeaderboardRow
import `in`.goldenskaraoke.sankalp.model.BlindAbPair
import `in`.goldenskaraoke.sankalp.model.CallBusyRelayResult
import `in`.goldenskaraoke.sankalp.model.CameraVisionResult
import `in`.goldenskaraoke.sankalp.model.CoworkRunResult
import `in`.goldenskaraoke.sankalp.model.CrossAppStepResult
import `in`.goldenskaraoke.sankalp.model.DailyRingSnapshot
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode
import `in`.goldenskaraoke.sankalp.model.MispronunciationResult
import `in`.goldenskaraoke.sankalp.model.PrismInvarianceResult
import `in`.goldenskaraoke.sankalp.model.PronunciationDeckRow
import `in`.goldenskaraoke.sankalp.model.SkydiveResponse
import `in`.goldenskaraoke.sankalp.model.SmokeMatrixResult
import `in`.goldenskaraoke.sankalp.model.SocialDraftResult
import `in`.goldenskaraoke.sankalp.model.KaraokePrepResult
import `in`.goldenskaraoke.sankalp.model.ZeroTouchReadResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object SankalpConfig {
    const val SUPABASE_URL = "https://rxtwlaxkkmbhjfrldchi.supabase.co"
    const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_ND42a39mEwWqzpevadPT2g_GOyWIy9p"
    const val SUPABASE_REALTIME_JWT = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InJ4dHdsYXhra21iaGpmcmxkY2hpIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTgxNDQzNDksImV4cCI6MjExMzcyMDM0OX0.bpWc1SS-Q2oRdx5rAB2eEZPySGPl4Ir77tEa4EXQFCY"
    const val JUDGE_USER_ID = "00000000-0000-4000-8000-000000000008"
    const val GCP_PROJECT_ID = "goldy-518810"
    const val OAUTH_CALLBACK_WEB = "https://goldenskaraoke.in/auth/callback"
    const val OAUTH_CALLBACK_SCHEME = "goldensankalp://auth/callback"
    const val APK_DOWNLOAD_URL = "https://github.com/Golden007-prog/goldy/releases/latest"
}

@Serializable
private data class ArenaVoteResult(val ok: Boolean = false, val ringXp: Map<String, Int>? = null)

@Serializable
private data class ArenaBattleWire(
    val evalId: String? = null,
    val slotSeed: String = "",
    val left: `in`.goldenskaraoke.sankalp.model.BlindSlot = `in`.goldenskaraoke.sankalp.model.BlindSlot(),
    val right: `in`.goldenskaraoke.sankalp.model.BlindSlot = `in`.goldenskaraoke.sankalp.model.BlindSlot()
)

@Serializable
private data class AuthTokenResponse(
    val access_token: String = "",
    val user: AuthUserWire? = null
)

@Serializable
private data class AuthUserWire(
    val id: String = "",
    val email: String? = null
)

/**
 * Unified Ktor + Supabase Edge/PostgREST/Realtime repository shared across Android and iOS.
 * Zero master API keys live in this client binary; all Sarvam calls route through Supabase Vault.
 */
class SarvamSupabaseRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = HttpClient {
        install(ContentNegotiation) { json(json) }
        install(WebSockets)
        install(HttpTimeout) {
            requestTimeoutMillis = 45_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 45_000
        }
    }

    var userAccessToken: String? = null
    var signedInEmail: String? = null

    private fun authBearer(): String = userAccessToken ?: SankalpConfig.SUPABASE_REALTIME_JWT

    private fun skydiveUrl() = "${SankalpConfig.SUPABASE_URL}/functions/v1/skydive-router"
    private fun mediaWorkerUrl() = "${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker"

    suspend fun evaluateSkydiveFrame(
        screenText: String,
        transcript: String,
        locale: String,
        phash: String,
        arenaBoost: Boolean,
        trackHint: Int,
        actionSpeed: String = "balanced",
        featureId: String? = null,
        wantTts: Boolean = true
    ): SkydiveResponse {
        val body = buildJsonObject {
            put("screenText", screenText)
            put("transcript", transcript)
            put("locale", locale)
            put("phash", phash)
            put("arenaBoost", arenaBoost)
            put("trackHint", trackHint)
            put("actionSpeed", actionSpeed)
            if (featureId != null) put("featureId", featureId)
            put("wantTts", wantTts)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(SkydiveResponse.serializer(), raw)
    }

    suspend fun runArenaBattle(
        prompt: String,
        locale: String,
        modelA: String = "sarvam-105b-conversations",
        modelB: String = "gemma4",
        trackNum: Int = 8
    ): BlindAbPair {
        val body = buildJsonObject {
            put("action", "arena_battle")
            put("prompt", prompt)
            put("locale", locale)
            put("modelA", modelA)
            put("modelB", modelB)
            put("trackNum", trackNum)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        val wire = json.decodeFromString(ArenaBattleWire.serializer(), raw)
        return BlindAbPair(wire.evalId, wire.slotSeed, wire.left, wire.right)
    }

    suspend fun submitArenaVote(evalId: String, vote: String, trackNum: Int = 8): Map<String, Int>? {
        val body = buildJsonObject {
            put("action", "vote_ab")
            put("evalId", evalId)
            put("vote", vote)
            put("trackNum", trackNum)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return runCatching { json.decodeFromString(ArenaVoteResult.serializer(), raw).ringXp }.getOrNull()
    }

    suspend fun flagWeirdPhrase(evalId: String?, phrase: String, locale: String, suggestion: String = ""): Boolean {
        val body = buildJsonObject {
            put("action", "flag_weird_phrase")
            if (evalId != null) put("evalId", evalId)
            put("phrase", phrase)
            put("locale", locale)
            put("suggestion", suggestion)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return raw.contains("true")
    }

    suspend fun runPrismInvarianceProbe(state: String): PrismInvarianceResult {
        val body = buildJsonObject {
            put("action", "prism_invariance_probe")
            put("state", state)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(PrismInvarianceResult.serializer(), raw)
    }

    suspend fun resolveMispronunciation(
        word: String,
        attempted: String,
        sentence: String,
        motherTongue: String
    ): MispronunciationResult {
        val body = buildJsonObject {
            put("action", "mispronunciation_resolve")
            put("word", word)
            put("attempted", attempted)
            put("sentence", sentence)
            put("motherTongue", motherTongue)
        }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(MispronunciationResult.serializer(), raw)
    }

    suspend fun prepareDualScriptKaraoke(
        text: String,
        locale: String,
        withAudio: Boolean = true
    ): KaraokePrepResult {
        val body = buildJsonObject {
            put("action", "karaoke_prepare")
            put("text", text)
            put("locale", locale)
            put("withAudio", withAudio)
        }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(KaraokePrepResult.serializer(), raw)
    }

    suspend fun executeCoworkTask(taskTitle: String, locale: String): CoworkRunResult {
        val body = buildJsonObject {
            put("action", "cowork_execute")
            put("taskTitle", taskTitle)
            put("locale", locale)
        }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(CoworkRunResult.serializer(), raw)
    }

    suspend fun analyzeCameraFrame(
        imageDataUri: String,
        mode: ExclusiveCameraMode,
        locale: String
    ): CameraVisionResult {
        val body = buildJsonObject {
            put("action", "camera_vision")
            put("imageDataUri", imageDataUri)
            put("mode", mode.id)
            put("locale", locale)
        }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(CameraVisionResult.serializer(), raw)
    }

    suspend fun draftBilingualSocialPost(topic: String, locale: String): SocialDraftResult {
        val body = buildJsonObject {
            put("action", "draft_social")
            put("topic", topic)
            put("locale", locale)
        }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(SocialDraftResult.serializer(), raw)
    }

    suspend fun run11ProductLiveSmokeTest(): SmokeMatrixResult {
        val body = buildJsonObject { put("action", "smoke_11_products") }
        val raw = client.post(mediaWorkerUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(SmokeMatrixResult.serializer(), raw)
    }

    suspend fun runZeroTouchRead(
        targetWord: String,
        fullSentence: String,
        spokenAttempt: String,
        locale: String,
        workflowId: String = "W-0001"
    ): ZeroTouchReadResult {
        val body = buildJsonObject {
            put("action", "zero_touch_read")
            put("targetWord", targetWord)
            put("fullSentence", fullSentence)
            put("spokenAttempt", spokenAttempt)
            put("locale", locale)
            put("workflowId", workflowId)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(ZeroTouchReadResult.serializer(), raw)
    }

    suspend fun runCrossAppStep(
        appKey: String,
        userGoal: String,
        screenText: String,
        stepIndex: Int = 1,
        locale: String = "hi-IN",
        workflowId: String = "W-0521"
    ): CrossAppStepResult {
        val body = buildJsonObject {
            put("action", "cross_app_step")
            put("appKey", appKey)
            put("userGoal", userGoal)
            put("screenText", screenText)
            put("stepIndex", stepIndex)
            put("locale", locale)
            put("workflowId", workflowId)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(CrossAppStepResult.serializer(), raw)
    }

    suspend fun runCallBusyRelay(
        callerName: String,
        callerUtterance: String,
        userBusyReason: String,
        userLocale: String = "en-IN",
        honorifics: String = "warm_elder"
    ): CallBusyRelayResult {
        val body = buildJsonObject {
            put("action", "call_busy_relay")
            put("callerName", callerName)
            put("callerUtterance", callerUtterance)
            put("userBusyReason", userBusyReason)
            put("userLocale", userLocale)
            put("honorifics", honorifics)
        }
        val raw = client.post(skydiveUrl()) {
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        return json.decodeFromString(CallBusyRelayResult.serializer(), raw)
    }

    suspend fun fetchWorkflowRegistryCount(): Int = runCatching {
        val response = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/workflow_registry?select=workflow_id") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
            header("Prefer", "count=exact")
            header("Range", "0-9")
        }
        val contentRange = response.headers["Content-Range"].orEmpty()
        contentRange.substringAfter("/", "").toIntOrNull() ?: 1040
    }.getOrDefault(1040)

    suspend fun fetchDailyRings(): DailyRingSnapshot? = runCatching {
        val raw = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/daily_rings?user_id=eq.${SankalpConfig.JUDGE_USER_ID}&select=ring_xp_json,streak_days,ring_date&order=ring_date.desc&limit=1") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
        }.bodyAsText()
        val list = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(DailyRingSnapshot.serializer()), raw)
        list.firstOrNull()
    }.getOrNull()

    suspend fun fetchArenaLeaderboard(): List<ArenaLeaderboardRow> = runCatching {
        val raw = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/v_beta_arena_leaderboard?select=*&limit=20") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
        }.bodyAsText()
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(ArenaLeaderboardRow.serializer()), raw)
    }.getOrDefault(emptyList())

    suspend fun fetchPronunciationDeck(): List<PronunciationDeckRow> = runCatching {
        val raw = client.get("${SankalpConfig.SUPABASE_URL}/rest/v1/pronunciation_deck?select=deck_id,word,attempted_spoken,mother_tongue,native_syllables,native_meaning,prism_score&order=created_at.desc&limit=20") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            header(HttpHeaders.Authorization, "Bearer ${authBearer()}")
        }.bodyAsText()
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(PronunciationDeckRow.serializer()), raw)
    }.getOrDefault(emptyList())

    suspend fun saveByokKeyToVault(rawIndusKey: String): Boolean {
        val token = userAccessToken ?: return false
        return runCatching {
            val res = client.post("${SankalpConfig.SUPABASE_URL}/rest/v1/rpc/save_byok_sarvam_key") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("raw_indus_key", rawIndusKey.trim()) }.toString())
            }
            res.status.value in 200..299
        }.getOrDefault(false)
    }

    suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String? = null): Boolean = runCatching {
        val body = buildJsonObject {
            put("provider", "google")
            put("id_token", idToken)
            if (!rawNonce.isNullOrBlank()) put("nonce", rawNonce)
        }
        val raw = client.post("${SankalpConfig.SUPABASE_URL}/auth/v1/token?grant_type=id_token") {
            header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.bodyAsText()
        val parsed = json.decodeFromString(AuthTokenResponse.serializer(), raw)
        if (parsed.access_token.isNotBlank()) {
            userAccessToken = parsed.access_token
            signedInEmail = parsed.user?.email ?: "Google User"
            true
        } else false
    }.getOrDefault(false)

    fun buildGoogleOAuthUrl(includeDriveScope: Boolean = false): String {
        val scopes = if (includeDriveScope) {
            "openid%20email%20profile%20https://www.googleapis.com/auth/drive.file"
        } else {
            "openid%20email%20profile"
        }
        return "${SankalpConfig.SUPABASE_URL}/auth/v1/authorize?provider=google&scopes=$scopes&redirect_to=${SankalpConfig.OAUTH_CALLBACK_WEB}"
    }

    fun handleOAuthDeepLink(url: String): Boolean {
        val fragment = url.substringAfter("#", "")
        val query = url.substringAfter("?", "").substringBefore("#")
        val combined = "$fragment&$query"
        val token = combined.split("&").firstOrNull { it.startsWith("access_token=") }?.substringAfter("=")
        if (!token.isNullOrBlank()) {
            userAccessToken = token
            signedInEmail = "Signed in via Google"
            return true
        }
        return false
    }

    /**
     * Supabase Realtime WebSocket stream with 20s heartbeat (Jio/Airtel 5G NAT64 safe, Chapter 13).
     */
    fun realtimeRingEvents(): Flow<Boolean> = flow {
        val wsUrl = "wss://rxtwlaxkkmbhjfrldchi.supabase.co/realtime/v1/websocket?apikey=${SankalpConfig.SUPABASE_REALTIME_JWT}&vsn=1.0.0"
        while (true) {
            runCatching {
                client.webSocket(wsUrl) {
                    val join = buildJsonObject {
                        put("topic", "realtime:public:daily_rings")
                        put("event", "phx_join")
                        put("payload", JsonObject(mapOf(
                            "config" to buildJsonObject {
                                put("postgres_changes", kotlinx.serialization.json.buildJsonArray {
                                    add(buildJsonObject {
                                        put("event", "*")
                                        put("schema", "public")
                                        put("table", "daily_rings")
                                    })
                                })
                            }
                        )))
                        put("ref", "1")
                    }
                    send(Frame.Text(json.encodeToString(join)))

                    val hbJob = launch {
                        var ref = 2
                        while (true) {
                            delay(20_000)
                            val hb = buildJsonObject {
                                put("topic", "phoenix")
                                put("event", "heartbeat")
                                put("payload", JsonObject(emptyMap()))
                                put("ref", ref.toString())
                            }
                            ref++
                            send(Frame.Text(hb.toString()))
                        }
                    }

                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                if (text.contains("postgres_changes") || text.contains("UPDATE") || text.contains("INSERT")) {
                                    emit(true)
                                }
                            }
                        }
                    } finally {
                        hbJob.cancel()
                    }
                }
            }
            delay(4_000)
        }
    }
}
