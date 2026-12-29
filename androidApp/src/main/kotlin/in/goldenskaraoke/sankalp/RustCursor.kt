package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CursorApp
import `in`.goldenskaraoke.sankalp.brain.CursorAppearance
import `in`.goldenskaraoke.sankalp.brain.CursorBox
import `in`.goldenskaraoke.sankalp.brain.CursorCommand
import `in`.goldenskaraoke.sankalp.brain.CursorDraft
import `in`.goldenskaraoke.sankalp.brain.CursorLabel
import `in`.goldenskaraoke.sankalp.brain.CursorMark
import `in`.goldenskaraoke.sankalp.brain.CursorMode
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.brain.CursorPolicy
import `in`.goldenskaraoke.sankalp.brain.CursorScreen
import `in`.goldenskaraoke.sankalp.brain.CursorSelection
import `in`.goldenskaraoke.sankalp.brain.CursorStep
import `in`.goldenskaraoke.sankalp.brain.CursorTarget
import kotlinx.serialization.json.*

/**
 * Private, synchronous JNI bridge. Only the native host supplies the already-filtered
 * control array. No raw tree, editor contents, token, recording or callback crosses it.
 * Rust chooses the target. During migration the existing Kotlin policy can veto a
 * disagreement. Missing libraries, malformed replies and mismatches never dispatch.
 */
internal class RustCursor(
    private val owner: String,
    private val id: Long,
    private val revision: Long,
    private val now: Long,
    private val text: String,
    private val intent: CursorCommand,
    private val screen: CursorScreen,
    private val previous: CursorSelection?,
    private val options: CursorOptions,
    private val appearance: CursorAppearance,
    private val typedGuide: Boolean = false
) {
    internal data class Draft(val selection: CursorSelection, val lease: CursorDraft)

    private fun wire(label: CursorLabel) = when (label) {
        CursorLabel.MyVoice -> "my_voice"
        CursorLabel.HandsFree -> "hands_free"
        CursorLabel.GoalSetup -> "goal_setup"
        CursorLabel.TeachWake -> "teach_wake"
        CursorLabel.TestVoice -> "test_voice"
        else -> label.name.lowercase()
    }

    private fun CursorBox.encode() = buildJsonObject {
        put("left", left)
        put("top", top)
        put("right", right)
        put("bottom", bottom)
    }

    private fun CursorTarget.encode() = buildJsonObject {
        put("identity", identity)
        put("label", wire(label))
        put("bounds", CursorBox(left, top, right, bottom).encode())
    }

    private fun CursorScreen.encode() = buildJsonObject {
        put("owner", this@encode.owner)
        put("app", app.name.lowercase())
        put("mode", mode.name.lowercase())
        put("window_id", windowId)
        put("targets", buildJsonArray { targets.forEach { add(it.encode()) } })
        put("viewport", viewport.encode())
        put("density", density)
        put("rotation", rotation)
        put("display_id", displayId)
        put("rtl", rtl)
        put("content_version", contentVersion)
        put("result_number", resultNumber)
    }

    private fun CursorSelection.encode() = buildJsonObject {
        put("screen", this@encode.screen.encode())
        put("target", target.encode())
        put("since_ms", since)
        put("choices", buildJsonArray { choices.forEach { add(it.encode()) } })
        put("grid", grid?.encode() ?: JsonNull)
        put("mark", mark.name.lowercase())
        put("continuous", continuous)
    }

    // Compare the complete typed intent, including direction, ordinal and literal text.
    // The Rust response never sends an edit payload back to the Android executor.
    private fun encodeIntent() = buildJsonObject {
        fun kind(name: String) { put("kind", name) }
        when (val c = intent) {
            CursorCommand.Show -> kind("show")
            CursorCommand.Hide -> kind("hide")
            CursorCommand.Yield -> kind("yield")
            CursorCommand.Activate -> kind("activate")
            CursorCommand.OpenResult -> kind("open_result")
            CursorCommand.Grid -> kind("grid")
            CursorCommand.Explain -> kind("explain")
            CursorCommand.Options -> kind("options")
            CursorCommand.Freeze -> kind("freeze")
            CursorCommand.Slower -> kind("slower")
            CursorCommand.FontHelp -> kind("font_help")
            CursorCommand.SearchNow -> kind("search_now")
            CursorCommand.Undo -> kind("undo")
            CursorCommand.Redo -> kind("redo")
            CursorCommand.Blocked, CursorCommand.Unsupported -> kind("blocked")
            is CursorCommand.Point -> {
                kind("point")
                put("label", wire(c.label))
            }
            is CursorCommand.Direct -> {
                kind("direct")
                put("label", wire(c.label))
            }
            is CursorCommand.Move -> {
                kind("move")
                put("direction", c.name.lowercase())
            }
            is CursorCommand.Motion -> {
                kind("motion")
                put("x", c.x)
                put("y", c.y)
                put("dp", c.dp)
                put("continuous", c.continuous)
            }
            is CursorCommand.Position -> {
                kind("position")
                put("x", c.x)
                put("y", c.y)
            }
            is CursorCommand.Pick -> {
                kind("pick")
                put("ordinal", c.ordinal)
                put("role", c.role?.let(::wire))
            }
            is CursorCommand.Cycle -> {
                kind("cycle")
                put("delta", c.delta)
            }
            is CursorCommand.Annotate -> {
                kind("annotate")
                put("mark", c.mark.name.lowercase())
            }
            is CursorCommand.Edit -> {
                kind("edit")
                put("replace", c.replace)
                put("text", c.text)
            }
            is CursorCommand.Scroll -> {
                kind("scroll")
                put("forward", c.forward)
            }
        }
    }

    private fun proposal(draft: Draft? = null): JsonObject? {
        if (owner.isBlank() || owner != screen.owner || id <= 0 || screen.mode == CursorMode.Off ||
            options.mode(screen.app) != screen.mode) return null
        val input = buildJsonObject {
            put("version", 1)
            put("id", id)
            put("revision", revision)
            put("now_ms", now)
            put("owner", owner)
            put("options", options.encode())
            put("appearance", appearance.encode())
            put("text", text)
            put("intent", encodeIntent())
            put("screen", screen.encode())
            put("previous", previous?.encode() ?: JsonNull)
            put("typed_guide", typedGuide)
            if (draft != null) put("draft", buildJsonObject {
                put("selection", draft.selection.encode())
                put("revision", draft.lease.revision)
                put("started_ms", draft.lease.started)
            })
        }
        val answer = GoldyRust.resolveCursor(input.toString()) ?: return null
        if (answer.length !in 1..4096) return null
        val value = Json.parseToJsonElement(answer).jsonObject
        return value.takeIf {
            it["version"]?.jsonPrimitive?.intOrNull == 1 &&
                it["id"]?.jsonPrimitive?.longOrNull == id &&
                it["revision"]?.jsonPrimitive?.longOrNull == revision
        }
    }

    private fun JsonObject.integer(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.box() = CursorBox(integer("left"), integer("top"), integer("right"), integer("bottom"))

    private fun decodeSelection(result: JsonObject): CursorSelection {
        val value = result.getValue("selection").jsonObject
        val index = value.integer("target")
        val tip = value.getValue("tip")
        val target = if (index == -1) {
            val bounds = tip.jsonObject.box()
            require(bounds.width == 1 && bounds.height == 1)
            CursorTarget(CursorLabel.Pointer, "tip", bounds.left, bounds.top, bounds.right, bounds.bottom)
        } else {
            require(tip == JsonNull)
            screen.targets[index]
        }
        val chosen = CursorSelection(
            screen, target, value.getValue("since_ms").jsonPrimitive.long,
            value.getValue("choices").jsonArray.map { screen.targets[it.jsonPrimitive.int] },
            value.getValue("grid").takeUnless { it == JsonNull }?.jsonObject?.box(),
            CursorMark.entries.single { it.name.lowercase() == value.getValue("mark").jsonPrimitive.content },
            value.getValue("continuous").jsonPrimitive.boolean
        )
        require(chosen.current(now, screen))
        return chosen
    }

    fun allowsDraft(draft: Draft): Boolean = runCatching {
        !typedGuide && draft.lease.active(now, revision) &&
            proposal(draft)?.get("kind")?.jsonPrimitive?.content == "draft"
    }.getOrDefault(false)

    fun resolve(): CursorStep = runCatching {
        val result = proposal() ?: return CursorStep.End(CursorPolicy.MANUAL)
        val veto = if (!typedGuide && intent is CursorCommand.Scroll &&
            screen.app in setOf(CursorApp.YouTube, CursorApp.Maps) && screen.mode == CursorMode.Direct &&
            previous != null && previous.current(now, screen)) {
            // This path has its own second, semantic list check in NativeListScroll.
            CursorStep.Change(previous, intent)
        } else CursorPolicy.resolve(intent, previous, screen, now, appearance)
        val kind = result.getValue("kind").jsonPrimitive.content
        if (kind == "end") return CursorStep.End(result.getValue("message").jsonPrimitive.content)
        val selected = decodeSelection(result)
        when {
            kind == "highlight" && veto is CursorStep.Highlight && selected == veto.selection ->
                CursorStep.Highlight(selected, result.getValue("message").jsonPrimitive.content)
            !typedGuide && kind == "activate" && veto is CursorStep.Activate &&
                selected == veto.selection && selected.actionable && screen.mode == CursorMode.Direct ->
                CursorStep.Activate(selected)
            !typedGuide && kind == "change" && veto is CursorStep.Change &&
                selected == veto.selection && screen.mode == CursorMode.Direct ->
                CursorStep.Change(selected, intent)
            else -> CursorStep.End(CursorPolicy.MANUAL)
        }
    }.getOrElse { CursorStep.End(CursorPolicy.MANUAL) }
}
