package `in`.goldenskaraoke.sankalp.brain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Installed by the native hosts. A practice response has no route to live app actions. */
object PracticeRuntime {
    private var invoke: ((String) -> String?)? = null
    fun install(handler: (String) -> String?) { invoke = handler }

    internal fun dispatch(request: String): String? = invoke?.invoke(request)

    internal fun destination(text: String): Int? {
        if (text.length > 160) return null
        return runCatching {
            val request = buildJsonObject { put("op", "exercise_link"); put("text", text) }
            val data = dispatch(request.toString()) ?: return null
            val result = Json.parseToJsonElement(data).jsonObject
            if (result["ok"]?.jsonPrimitive?.booleanOrNull != true) return null
            result["result"]?.jsonPrimitive?.intOrNull?.takeIf { it >= 0 }
        }.getOrNull()
    }
}

@Serializable
internal data class TaskCard(val id: Int, val group: Int, val title: String,
    val kind: String, val left: String, val right: String)

@Serializable
internal data class TaskPage(val available: Int, val total: Int, val groups: List<String>, val items: List<TaskCard>)

@Serializable
internal data class TaskFrame(
    val card: TaskCard, val left_detail: String, val right_detail: String, val target: Int?,
    val choosing: Boolean, val opened: Int?, val output: String, val feedback: String, val next: String,
    val paused: Boolean, val stopped: Boolean, val effects: Int
)

/** Holds only the canonical commands returned by Rust, for this screen and this account. */
internal class TaskSession(
    private val owner: String,
    private val dispatch: (String) -> String? = PracticeRuntime::dispatch
) {
    private val history = mutableListOf<String>()
    private var lastTime = 0L
    private var expires = 0L
    private var closed = false
    private var current = 0

    private fun call(op: String, build: JsonObjectBuilder.() -> Unit): JsonElement? = runCatching {
        val request = buildJsonObject { put("op", op); build() }.toString()
        val response = dispatch(request)?.takeIf { it.length <= 32_768 } ?: return null
        val envelope = Json.parseToJsonElement(response).jsonObject
        envelope["result"]?.takeIf { envelope["ok"]?.jsonPrimitive?.booleanOrNull == true }
    }.getOrNull()

    fun browse(filter: String, group: Int?, offset: Int): TaskPage? {
        if (closed || offset < 0 || filter.length > 80) return null
        val data = call("exercises") {
            put("query", filter)
            group?.let { put("group", it) }
            put("offset", offset)
            put("limit", 8)
        } ?: return null
        return runCatching { Json.decodeFromJsonElement<TaskPage>(data) }.getOrNull()
    }

    fun close() {
        closed = true
        current = 0
        history.clear()
        expires = 0
    }

    fun start(account: String, id: Int, now: Long): TaskFrame? {
        if (closed || account != owner || now < lastTime || id < 1) return fail()
        history.clear()
        current = id
        expires = 0
        return render(now)
    }

    private fun fail(): TaskFrame? { close(); return null }

    fun step(account: String, text: String, now: Long): TaskFrame? {
        if (closed || account != owner || current <= 0 || now < lastTime) return fail()
        val command = call("exercise_step") { put("text", text.take(1024)) } as? JsonPrimitive ?: return fail()
        val step = command.content
        if (!command.isString || step.length > 64 || text.length > 240) return fail()
        if (step == "Goldy stop") return fail()
        if (step == "Start over") return start(account, current, now)
        if (expires > 0 && now >= expires && step != "Expire") history.add("Expire")
        if (history.size >= 48) return fail()
        history.add(step)
        return render(now)
    }

    private fun render(now: Long): TaskFrame? {
        val data = call("exercise") {
            put("id", current)
            putJsonArray("commands") { history.forEach { add(it) } }
        } ?: return fail()
        val frame = runCatching { Json.decodeFromJsonElement<TaskFrame>(data) }.getOrNull() ?: return fail()
        if (frame.card.id != current || frame.stopped) return fail()
        expires = if (frame.choosing || frame.target != null) now + 15_000L else 0L
        lastTime = now
        return frame
    }
}
