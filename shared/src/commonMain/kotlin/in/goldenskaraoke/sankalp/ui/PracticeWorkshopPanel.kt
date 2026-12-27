package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Language
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Preferences
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.State
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Topic

/** Touch exercises use only fixed, fictional examples. The main practice commands remain separate. */
@Composable
internal fun PracticeWorkshopPanel(owner: String, paused: Boolean) {
    if (owner.isBlank()) return
    val p = LocalGoldyPalette.current
    var expanded by remember(owner) { mutableStateOf(false) }
    var state by remember(owner) { mutableStateOf(State()) }
    TextButton(
        { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { expanded.let { stateDescription = if (it) "Expanded" else "Collapsed" } }
    ) {
        Text(if (expanded) "Hide everyday lessons" else "More practice · Everyday lessons",
            color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
    if (!expanded) return
    if (paused) {
        Text("Resume practice to continue the example.", color = p.muted, fontSize = 16.sp)
        return
    }
    Column(Modifier.fillMaxWidth().background(p.surfaceSubtle, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Tap through an example", color = p.text, fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        Text("Sample data only. Nothing opens, sends or saves. Switching lessons clears the sample draft.",
            fontSize = 15.sp, color = p.muted, lineHeight = 21.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Topic.entries.forEach { topic ->
                SelectPill(topic.title, state.topic == topic, { if (topic != state.topic) state = state.switch(topic) },
                    Modifier.heightIn(min = 48.dp).semantics { selected = state.topic == topic })
            }
        }
        val topic = state.topic
        val current = state.step
        val prefs = state.prefs
        val size = if (prefs.largeType) 21.sp else 16.sp
        Text(if (state.complete) "${topic.title} · Complete" else "${topic.title} · Step ${current + 1} of ${topic.steps.size}",
            color = p.text, fontWeight = FontWeight.Bold, fontSize = size)
        when (topic) {
            Topic.Shopping, Topic.Travel -> {
                SelectPill(if (prefs.preferQuick) "Prefer lower cost" else "Prefer less time", false,
                    { state = state.preferences(prefs.copy(preferQuick = !prefs.preferQuick)) },
                    Modifier.heightIn(min = 48.dp))
                val (first, second) = state.offers
                for (offer in if (current == 0 && topic == Topic.Travel) listOf(first) else listOf(first, second)) {
                    val price = if (current > 0 && topic == Topic.Shopping)
                        "₹${offer.price} + ₹${offer.delivery} delivery = ₹${offer.total}" else "₹${offer.price}"
                    Text("${offer.name} · $price · ${offer.minutes} min", color = p.text, fontSize = size)
                }
            }
            Topic.Message -> {
                Text(if (current == 1) "📎  Attach file  ←" else "📎  Attach file", color = p.text,
                    fontSize = size, fontWeight = if (current == 1) FontWeight.Bold else FontWeight.Normal)
                if (current in 2..3 && state.draft.preview == null) {
                    SelectPill(if (state.seven) "Change to six" else "Change to seven", false,
                        { state = state.changeTime() }, Modifier.heightIn(min = 48.dp))
                }
            }
            Topic.Work -> {
                if (state.draft.value.isBlank()) Text("Attendance\nThe day when the greatest number of people came was Tuesday, with 23 people.",
                    color = p.text, fontSize = size)
                state.attendance.forEach { (name, count) ->
                    Text("$name · $count", color = p.text, fontSize = size)
                    if (current >= 2) Box(Modifier.fillMaxWidth(count / 23f).height(7.dp).background(p.ink))
                }
            }
            Topic.Reading -> {
                Text(state.sentence, color = p.text, fontSize = size,
                    textDecoration = if (current > 0) TextDecoration.Underline else TextDecoration.None)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Language.entries.forEach { language ->
                        SelectPill(language.name, prefs.language == language, { state = state.preferences(prefs.copy(language = language)) },
                            Modifier.heightIn(min = 48.dp).semantics { selected = prefs.language == language })
                    }
                }
            }
            Topic.Gestures -> if (current > 0) WorkshopPath(current, state.hint)
            Topic.LargeText -> {
                if (current == 0 || state.complete) Text("Sample letters", color = p.text, fontSize = 16.sp)
                if (current == 1) Text("Display  →  Font size", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (current >= 2) Text("Sample letters", color = p.text, fontSize = 25.sp)
                SelectPill(if (prefs.largeType) "Use standard lesson text" else "Use larger lesson text", false,
                    { state = state.preferences(prefs.copy(largeType = !prefs.largeType)) }, Modifier.heightIn(min = 48.dp))
            }
        }
        Text(state.hint, color = p.text, fontSize = size, lineHeight = if (prefs.largeType) 28.sp else 22.sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        val draft = state.draft
        if (draft.value.isNotBlank()) Text("Sample draft\n${draft.value}", color = p.text, fontSize = size)
        val preview = draft.preview
        val next = state.next
        // Capture the visible step. A delayed second click cannot apply the following step.
        val expected = state
        fun change(block: (State) -> State) {
            if (state === expected) state = block(expected)
        }
        if (preview != null) {
            Text("Preview\n$preview", color = p.text, fontSize = size, fontWeight = FontWeight.SemiBold)
            WorkshopAction("Apply to sample") { change { it.apply() } }
            WorkshopAction("Discard preview") { change { it.discard() } }
        } else if (next != null) {
            WorkshopAction(next) { change { it.request(next) } }
        }
        if (preview == null && draft.previous != null && !(topic == Topic.Message && state.complete))
            WorkshopAction("Undo sample edit") { change { it.undo() } }
        if (preview == null && draft.redo != null) WorkshopAction("Redo sample edit") { change { it.redo() } }
        Text("Preferences last only while this practice sheet is open.", color = p.muted, fontSize = 14.sp)
        WorkshopAction("Reset this lesson") { state = state.switch(topic) }
        WorkshopAction("Forget lesson preferences") { state = state.preferences(Preferences()) }
    }
}

@Composable
private fun WorkshopAction(label: String, run: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick = run, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
        Text(label, fontSize = 16.sp)
    }
}

@Composable
private fun WorkshopPath(step: Int, description: String) {
    val p = LocalGoldyPalette.current
    Canvas(Modifier.fillMaxWidth().height(90.dp).semantics { contentDescription = description }) {
        val ink = p.ink
        fun arrow(from: Offset, to: Offset) {
            val heading = (to - from) / (to - from).getDistance().coerceAtLeast(1f)
            val back = to - heading * 10.dp.toPx()
            val side = Offset(-heading.y, heading.x) * 6.dp.toPx()
            drawCircle(ink, radius = 5.dp.toPx(), center = from)
            drawLine(ink, from, to, 2.dp.toPx())
            drawLine(ink, back + side, to, 2.dp.toPx())
            drawLine(ink, back - side, to, 2.dp.toPx())
        }
        when (step) {
            1 -> arrow(Offset(center.x, size.height * .85f), Offset(center.x, size.height * .15f))
            2 -> arrow(Offset(size.width * .15f, size.height * .8f), Offset(size.width * .85f, size.height * .2f))
            else -> {
                arrow(center.copy(x = size.width * .44f), Offset(size.width * .1f, center.y))
                arrow(center.copy(x = size.width * .56f), Offset(size.width * .9f, center.y))
            }
        }
    }
}
