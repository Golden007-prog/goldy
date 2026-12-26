package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.afterDays
import `in`.goldenskaraoke.sankalp.brain.lifeToday
import `in`.goldenskaraoke.sankalp.model.*
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.platform.normalizeWhatsAppDigits
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

private val queueNumbers = TextStyle(fontFeatureSettings = "tnum")

@Composable
private fun QueueNote(text: String) {
    if (text.isNotBlank()) Text(text, style = queueNumbers, fontSize = 13.sp, lineHeight = 19.sp, color = LocalGoldyPalette.current.muted)
}

@Composable
private fun QueueTitle(text: String) {
    Text(text, style = queueNumbers, fontSize = 16.sp, lineHeight = 21.sp, color = LocalGoldyPalette.current.text, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun QueueGroup(content: @Composable ColumnScope.() -> Unit) {
    SmokedGlassCard {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun QueueActions(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content
    )
}

@Composable
private fun QueueButton(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)
    ) { Text(title, fontWeight = FontWeight.Bold, style = queueNumbers) }
}

@Composable
private fun QueueField(
    title: String, text: String, modifier: Modifier = Modifier, lines: Int = 1,
    type: KeyboardType = KeyboardType.Text, onEdit: (String) -> Unit
) {
    OutlinedTextField(
        text, onEdit, label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(keyboardType = type), minLines = lines, maxLines = if (lines == 1) 1 else 8,
        singleLine = lines == 1, modifier = modifier.fillMaxWidth(), textStyle = queueNumbers,
        shape = RoundedCornerShape(14.dp), colors = goldyFieldColors()
    )
}

@Composable
private fun QueueTime(
    bridge: PlatformBridge, preset: ReminderSlot, button: String, onConfirm: (PlannedReminder) -> Unit
) {
    val first = remember(preset) { preset.plan() }
    var date by remember(first) { mutableStateOf(first.label.substringBefore(" · ")) }
    var time by remember(first) { mutableStateOf(first.label.substringAfter(" · ")) }
    val today = lifeToday()
    var expired by remember(date, time) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QueueActions {
            listOf(today to "Today", today.afterDays(1) to "Tomorrow", today.afterDays(7) to "In one week").forEach { (day, label) ->
                SelectPill(label, date == day.toString(), { date = day.toString() })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QueueField("YYYY-MM-DD", date, Modifier.weight(1.3f)) { date = it.take(10) }
            QueueField("HH:mm", time, Modifier.weight(1f)) { time = it.take(5) }
        }
        val plan = customReminder(date, time)
        if (plan == null || expired) QueueNote("Choose a future date and a valid 24-hour time.")
        if (!bridge.isAndroid) QueueNote("This saves your plan here. Use Reminders on your iPhone for the alert.")
        else if (bridge.getPermissionChecklist().any { it.first == "Reminders" && !it.second }) {
            QueueNote("With notifications off, your plan is saved without an alert.")
            SelectPill("Allow reminders", false, { bridge.requestFeaturePermission("reminders") })
        }
        QueueButton(button, plan != null && !expired) {
            val current = customReminder(date, time)
            if (current == null) expired = true else onConfirm(current)
        }
    }
}

private fun reminderFeedback(ok: Boolean, plan: PlannedReminder, android: Boolean): String = when {
    ok -> "Reminder set · ${plan.label}"
    android -> "Saved without an alert. Check notification permissions."
    else -> "Saved without an alert. Set one in Reminders."
}

@Composable
fun FamilyConnectScreen(
    familyList: List<FamilyContact>,
    onAddFamilyContact: (FamilyContact) -> Unit,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    legacyRepo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf("") }
    val greetings = rememberAccountList(bridge, "greetings", ScheduledGreetingItem.serializer())
    val calls = rememberAccountList(bridge, "calls", FamilyCallPlan.serializer())
    var showAssistant by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Call family more", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = p.text)
                val pending = greetings.count { !it.sent }
                if (familyList.isNotEmpty()) QueueNote("${familyList.size} contacts · ${calls.size} calls planned · $pending greetings")
            }
            if (familyList.isNotEmpty() || showAdd) {
                SelectPill(if (showAdd) "Close" else "+ Add", false, { showAdd = !showAdd })
            }
        }
        if (showAdd) QueueGroup {
            QueueTitle("Add a contact")
            QueueField("Name", name) { name = it.take(80) }
            QueueField("Relationship (optional)", relation) { relation = it.take(50) }
            QueueField("Phone or WhatsApp", phone, type = KeyboardType.Phone) { phone = it.take(30) }
            QueueNote("Saving also syncs this contact’s name, relationship and number to your Goldy account.")
            val number = familyPhone(phone)
            val duplicate = number != null && familyList.any { normalizeWhatsAppDigits(it.phone) == normalizeWhatsAppDigits(number) }
            if (duplicate) QueueNote("That number is already in your family list.")
            else if (phone.isNotBlank() && number == null) QueueNote("Enter a 10–15 digit phone number.")
            QueueButton("Save contact", name.isNotBlank() && number != null && !duplicate) {
                val member = FamilyContact("fm-${Clock.System.now().toEpochMilliseconds()}", name.trim(), relation.trim(),
                    number ?: return@QueueButton, selectedLang.code, "", "")
                onAddFamilyContact(member)
                scope.launch { repo.syncFamilyContactToCloud(member.name, member.relation, member.phone, member.preferredLocale, "") }
                name = ""
                relation = ""
                phone = ""
                showAdd = false
                onFeedback("${member.name} added to Family.")
            }
        }
        if (familyList.isEmpty() && !showAdd) QueueGroup {
            Icon(Icons.Rounded.Call, null, tint = p.ink, modifier = Modifier.size(24.dp))
            QueueTitle("Who would you like to call?")
            QueueNote("Add someone to plan your next call or write a greeting in ${selectedLang.nativeName}.")
            QueueButton("Add first contact") { showAdd = true }
        }

        val planned = calls.sortedBy { it.due }
        if (planned.isNotEmpty()) QueueGroup {
            QueueTitle("Planned calls")
            planned.forEach { call ->
                val contact = familyList.firstOrNull { it.phone == call.phone }
                QueueNote("${contact?.name ?: "Family"} · ${call.due}")
                QueueActions {
                    if (contact != null) SelectPill("Open dialer", true, { bridge.placePhoneCall(contact.phone) })
                    SelectPill("Mark done", false, {
                        call.reminderId?.let(bridge::cancelGoalReminder)
                        calls.remove(call)
                        onFeedback("Call marked complete.")
                    })
                }
            }
        }

        val pending = greetings.filterNot { it.sent }.sortedBy { it.scheduledLabel }
        if (pending.isNotEmpty()) QueueGroup {
            QueueTitle("Greetings to review")
            pending.forEach { greeting ->
                QueueNote("${greeting.contactName} · ${greeting.scheduledLabel}")
                Text(greeting.messageText, fontSize = 14.sp, lineHeight = 20.sp, color = p.text)
                QueueActions {
                    SelectPill("Review in WhatsApp", true, {
                        if (shareableDraft(greeting.messageText)) bridge.openWhatsAppChat(greeting.phone, greeting.messageText)
                        else onFeedback("Keep verification codes private.")
                    })
                    SelectPill("Mark sent", false, {
                        val index = greetings.indexOf(greeting)
                        if (index >= 0) {
                            appointmentId(greeting.id)?.let(bridge::cancelGoalReminder)
                            greetings[index] = greeting.copy(sent = true)
                        }
                    })
                }
            }
        }
        familyList.forEach { member ->
            key(member.phone) {
                QueueGroup {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(p.surfaceSubtle), contentAlignment = Alignment.Center) {
                            Text(member.name.take(1).uppercase(), fontSize = 18.sp, color = p.ink, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            QueueTitle(member.name)
                            QueueNote(listOf(member.relation, "•••• ${member.phone.takeLast(4)}").filter { it.isNotBlank() }.joinToString(" · "))
                        }
                        if (member.birthdayMmDd.isNotBlank()) GoldyGlassBadge(member.birthdayMmDd)
                    }
                    val callMode = "call:${member.phone}"
                    val greetingMode = "draft:${member.phone}"
                    QueueActions {
                        SelectPill("Call", true, { bridge.placePhoneCall(member.phone) })
                        SelectPill("Remind me", expanded == callMode, { expanded = if (expanded == callMode) "" else callMode })
                        SelectPill("WhatsApp", expanded == greetingMode, { expanded = if (expanded == greetingMode) "" else greetingMode })
                    }
                    if (expanded == callMode) {
                        QueueNote("Pick a time to call ${member.name}. You open the dialer yourself.")
                        QueueTime(bridge, ReminderSlot.EveningGreeting, "Plan call") { due ->
                            if (calls.any { it.phone == member.phone && it.due == due.label }) {
                                onFeedback("This call is already planned.")
                                return@QueueTime
                            }
                            val id = bridge.allocateAppointment()
                            calls.add(0, FamilyCallPlan(member.phone, due.label, id))
                            val ok = id != null && bridge.scheduleGoalReminder(id, "Time for a call", "Open Family to see your planned call.", due.dueAtMillis, "family")
                            onFeedback(reminderFeedback(ok, due, bridge.isAndroid))
                            expanded = ""
                        }
                    }
                    if (expanded == greetingMode) GreetingEditor(member, selectedLang, repo, bridge, onFeedback) { occasion, message, due ->
                        val id = bridge.allocateAppointment()
                        val item = ScheduledGreetingItem(id?.let { "alert-$it" } ?: "gr-${Clock.System.now().toEpochMilliseconds()}",
                            member.name, member.phone, occasion, message, due.label, false)
                        greetings.add(0, item)
                        val ok = id != null && bridge.scheduleGoalReminder(id, "Family greeting", "Open Family to review your greeting.", due.dueAtMillis, "family")
                        onFeedback(reminderFeedback(ok, due, bridge.isAndroid))
                        expanded = ""
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { stateDescription = if (showAssistant) "Expanded" else "Collapsed" }
            .goldyClick { showAssistant = !showAssistant },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Shield, null, tint = p.ink)
            Text("Call assistant", color = p.text, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Icon(if (showAssistant) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = p.ink)
        }
        if (showAssistant) QueueGroup {
            var busy by remember { mutableStateOf(false) }
            var reply by remember { mutableStateOf("") }
            QueueNote("Preview a short reply for when you’re busy. Keep verification codes private.")
            QueueActions {
                if (bridge.isAndroid) SelectPill(if (bridge.isCallScreeningEnabled()) "Active" else "Set up", false, { bridge.requestCallScreeningRole() })
                SelectPill(if (busy) "Preparing…" else "Preview", true, {
                    if (busy) return@SelectPill
                    busy = true
                    scope.launch {
                        val res = runCatching { legacyRepo.runCallBusyRelay("Caller", "Can you talk now?",
                            "I'm busy right now. I'll call you back soon.", selectedLang.code) }.getOrNull()
                        ensureActive()
                        if (res != null && shareableDraft(res.relaySpokenToCaller)) {
                            reply = res.relaySpokenToCaller
                            res.audioBase64?.let { bridge.playBase64Wav(it) }
                        } else reply = "Preview unavailable. Try again later."
                        busy = false
                    }
                })
            }
            QueueNote(reply)
        }
    }
}

@Composable
private fun GreetingEditor(
    member: FamilyContact, lang: IndicLanguage, repo: ConsumerRepository, bridge: PlatformBridge, feedback: (String) -> Unit,
    onSchedule: (String, String, PlannedReminder) -> Unit
) {
    val scope = rememberCoroutineScope()
    var occasion by remember { mutableStateOf("Check-in") }
    var text by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    DisposableEffect(bridge) {
        onDispose { if (playing) bridge.stopAudio() }
    }
    QueueNote("Write your own or ask Goldy for a draft in ${lang.nativeName}. You send it in WhatsApp.")
    QueueActions {
        listOf("Check-in", "Good morning", "Birthday", "Festival", "Reached safely").forEach { option ->
            SelectPill(option, occasion == option, { if (!busy) occasion = option })
        }
    }
    QueueField("Greeting for ${member.name}", text, lines = 2) {
        if (playing) bridge.stopAudio()
        playing = false
        audio = null
        text = it.take(2000)
    }
    if (text.isBlank()) QueueButton(if (busy) "Writing…" else "Write greeting", !busy) {
        busy = true
        scope.launch {
            val res = repo.composeFamilyGreeting(member.name, member.relation, occasion, lang.code)
            ensureActive()
            busy = false
            if (text.isNotBlank()) return@launch
            if (shareableDraft(res.messageText)) {
                text = res.messageText
                audio = res.audioBase64
            } else feedback("Write a greeting to continue.")
        }
    } else if (!shareableDraft(text)) {
        QueueNote("Remove verification codes before saving or sharing.")
    } else {
        audio?.let { wav ->
            BulbulWaveformPill("Voice preview", playing, LocalGoldyPalette.current.ink, onTogglePlay = {
                if (playing) bridge.stopAudio() else bridge.playBase64Wav(wav)
                playing = !playing
            })
        }
        QueueActions {
            SelectPill("Review in WhatsApp", true, { bridge.openWhatsAppChat(member.phone, text.trim()) })
            SelectPill("Schedule", planning, { planning = !planning })
        }
        if (planning) QueueTime(bridge, ReminderSlot.EveningGreeting, "Remind me to review") { onSchedule(occasion, text.trim(), it) }
    }
}

@Composable
fun SocialBufferScreen(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    val posts = rememberAccountList(bridge, "posts", SocialBufferItem.serializer())
    val channels = remember { mutableStateListOf("LinkedIn") }
    var draft by remember { mutableStateOf("") }
    var previousDraft by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var planning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var section by remember { mutableStateOf("scheduled") }
    val queue = posts.filter { it.status == section }.let { list ->
        if (section == "scheduled") list.sortedBy { it.scheduledSlot } else list
    }

    fun store(item: SocialBufferItem, plan: PlannedReminder?, existing: SocialBufferItem? = null) {
        val id = if (plan == null) null else appointmentId(item.id) ?: bridge.allocateAppointment()
        val saved = if (id == null) item else item.copy(id = "alert-$id")
        if (existing == null) {
            posts.add(0, saved)
            draft = ""
            previousDraft = ""
            planning = false
            hint = ""
        } else {
            val i = posts.indexOf(existing)
            if (i < 0) return
            posts[i] = saved
        }
        section = item.status
        if (plan == null) onFeedback("Saved to Ideas on this device.")
        else {
            val ok = id != null && bridge.scheduleGoalReminder(id, "Post reminder", "Open Post to review your draft.", plan.dueAtMillis, "post")
            if (!ok && existing?.status == "scheduled") id?.let(bridge::cancelGoalReminder)
            onFeedback(reminderFeedback(ok, plan, bridge.isAndroid))
        }
    }
    fun save(plan: PlannedReminder?) {
        val item = queueDraft("ps-${Clock.System.now().toEpochMilliseconds()}", channels, draft, plan)
            ?: return onFeedback("Write a draft without private codes.")
        store(item, plan)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Post more online", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = p.text)
            QueueNote("Save a draft offline. Share it when you’re ready.")
        }
        QueueGroup {
            QueueActions {
                listOf("LinkedIn", "X", "Instagram", "YouTube Shorts").forEach { channel ->
                    val active = channel in channels
                    SelectPill(channel, active, {
                        if (busy) return@SelectPill
                        if (active && channels.size > 1) channels.remove(channel) else if (!active) channels.add(channel)
                    })
                }
            }
            QueueField("What’s on your mind?", draft, lines = 3) {
                draft = it.take(4000)
                previousDraft = ""
                hint = ""
            }
            val canSave = shareableDraft(draft)
            if (draft.isNotBlank() && !canSave) QueueNote("Remove verification codes before saving or sharing.")
            if (canSave) {
                QueueActions {
                    SelectPill("Save idea", true, { save(null) })
                    SelectPill("Queue", planning, { planning = !planning })
                    SelectPill("Share", false, { bridge.shareText(draft.trim()) })
                }
                if (planning) {
                    QueueNote("Queue a reminder to review this post. Sharing stays in your hands.")
                    QueueTime(bridge, ReminderSlot.EveningPost, "Add to queue") { save(it) }
                }
                if (previousDraft.isNotBlank()) {
                    QueueNote(hint)
                    SelectPill("Restore original", false, {
                        draft = previousDraft
                        previousDraft = ""
                        hint = ""
                    })
                } else {
                    SelectPill(if (busy) "Polishing…" else "Polish with Goldy", false, {
                        if (busy) return@SelectPill
                        busy = true
                        val original = draft
                        val platforms = channels.joinToString(",")
                        scope.launch {
                            val result = repo.composeBufferPost(original.trim(), platforms, profile.roleAmbition, selectedLang.code)
                            ensureActive()
                            busy = false
                            if (draft != original) return@launch
                            if (result.ok && result.polishedContent.length <= 4000 && shareableDraft(result.polishedContent)) {
                                previousDraft = original
                                draft = result.polishedContent
                                hint = result.bestTimeTip.takeIf(::shareableDraft).orEmpty()
                            } else onFeedback("Your original is ready to save. Try polishing again later.")
                        }
                    })
                }
            } else if (draft.isBlank()) QueueNote("Type an idea to save, schedule or polish it.")
        }

        QueueActions {
            listOf("scheduled" to "Queue", "idea" to "Ideas", "published" to "Posted").forEach { (status, label) ->
                SelectPill("$label (${posts.count { it.status == status }})", section == status, { section = status })
            }
        }
        if (queue.isEmpty()) QueueNote(when (section) {
            "scheduled" -> "Your queue is empty. Choose Queue on a draft to pick a date and time."
            "idea" -> "Ideas stay here until you’re ready to schedule or share them."
            else -> "Posts you mark as published will appear here."
        })
        queue.forEach { item ->
            key(item.id) {
                QueueGroup {
                    QueueTitle(item.platforms)
                    QueueNote(item.scheduledSlot)
                    Text(item.content, fontSize = 14.sp, lineHeight = 21.sp, color = p.text)
                    if (item.status != "published") {
                        var chooseTime by remember { mutableStateOf(false) }
                        QueueActions {
                            SelectPill("Share", true, {
                                if (shareableDraft(item.content)) bridge.shareText(item.content)
                                else onFeedback("Keep verification codes private.")
                            })
                            SelectPill(if (item.status == "idea") "Queue" else "Reschedule", chooseTime, { chooseTime = !chooseTime })
                            SelectPill("Mark posted", false, {
                                val i = posts.indexOf(item)
                                if (i >= 0) {
                                    appointmentId(item.id)?.let(bridge::cancelGoalReminder)
                                    posts[i] = item.copy(status = "published", scheduledSlot = "")
                                }
                                onFeedback("Moved to Posted.")
                            })
                        }
                        if (chooseTime) QueueTime(bridge, ReminderSlot.TomorrowPost, if (item.status == "idea") "Add to queue" else "Change time") { due ->
                            store(item.copy(status = "scheduled", scheduledSlot = due.label), due, item)
                            chooseTime = false
                        }
                    }
                }
            }
        }
    }
}
