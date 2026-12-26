package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.ScheduledGreetingItem
import `in`.goldenskaraoke.sankalp.model.SocialBufferItem
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.platform.normalizeWhatsAppDigits
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
private fun famFieldColors() = goldyFieldColors()

private val queueNumbers = TextStyle(fontFeatureSettings = "tnum")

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
    var showAddForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newRelation by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }

    var selectedMember by remember(familyList.firstOrNull()) { mutableStateOf(familyList.firstOrNull()) }
    var occasion by remember { mutableStateOf("Daily Check-in") }
    var slot by remember { mutableStateOf(ReminderSlot.EveningGreeting) }
    var draftMsg by remember(selectedMember, occasion, selectedLang.code) { mutableStateOf("") }
    var draftAudio by remember(selectedMember, occasion, selectedLang.code) { mutableStateOf<String?>(null) }
    var busyDraft by remember { mutableStateOf(false) }
    var busyRelayResult by remember { mutableStateOf<String?>(null) }
    var busyRelayCheck by remember { mutableStateOf(false) }
    var playingGreeting by remember { mutableStateOf(false) }
    val scheduledGreetings = rememberAccountList(bridge, "greetings", ScheduledGreetingItem.serializer())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Family", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text("Calls and WhatsApp greetings", fontSize = 13.sp, color = p.muted)
            }
            OutlinedButton(
                onClick = { showAddForm = !showAddForm },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
            ) {
                if (!showAddForm) Icon(Icons.Rounded.Add, null, tint = p.ink, modifier = Modifier.size(16.dp))
                Text(if (showAddForm) "Close" else "Add", fontSize = 12.sp, color = p.text)
            }
        }

        if (showAddForm) {
            SmokedGlassCard(cornerRadius = 22.dp) {
                Text("Add a contact", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = newName, onValueChange = { newName = it.take(80) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = famFieldColors())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = newRelation, onValueChange = { newRelation = it.take(50) }, label = { Text("Relationship") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = famFieldColors())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newPhone,
                    onValueChange = { newPhone = it.take(30) },
                    label = { Text("Phone / WhatsApp") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = famFieldColors()
                )
                Spacer(Modifier.height(8.dp))
                val cleanNumber = newPhone.filterNot { it.isWhitespace() || it in "()-" }
                val validNumber = cleanNumber.removePrefix("+").let { it.length in 10..15 && it.all(Char::isDigit) }
                val duplicate = familyList.any { normalizeWhatsAppDigits(it.phone) == normalizeWhatsAppDigits(cleanNumber) }
                if (newPhone.isNotBlank() && (!validNumber || duplicate)) {
                    Text(if (duplicate) "That number is already saved." else "Enter a 10–15 digit phone number.", color = p.muted, fontSize = 13.sp)
                }
                Button(
                    onClick = {
                        val member = FamilyContact("fm-${familyList.size + 1}", newName.trim(), newRelation.trim(), cleanNumber, selectedLang.code, "", "")
                        onAddFamilyContact(member)
                        scope.launch { repo.syncFamilyContactToCloud(member.name, member.relation, member.phone, member.preferredLocale, "") }
                        newName = ""
                        newPhone = ""
                        newRelation = ""
                        showAddForm = false
                        onFeedback("${member.name} added to Family.")
                    },
                    enabled = validNumber && !duplicate && newName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                ) { Text("Save Contact", fontWeight = FontWeight.Bold) }
            }
        }

        if (familyList.isEmpty() && !showAddForm) {
            SmokedGlassCard(borderBrush = p.accentBrush) {
                Icon(Icons.Rounded.Call, null, tint = p.ink, modifier = Modifier.size(24.dp))
                Spacer(Modifier.height(16.dp))
                Text("Keep someone close", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(8.dp))
                Text("Add a family member to open their number in the dialer or prepare a greeting in ${selectedLang.nativeName}.", fontSize = 14.sp, lineHeight = 20.sp, color = p.muted)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { showAddForm = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) { Text("Add first contact", fontWeight = FontWeight.Bold) }
            }
        }

        familyList.forEach { member ->
            SmokedGlassCard(cornerRadius = 22.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(p.surfaceSubtle),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(member.name.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(member.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                        Text(listOf(member.relation, "•••• ${member.phone.takeLast(4)}").filter { it.isNotBlank() }.joinToString(" · "), style = queueNumbers, fontSize = 13.sp, color = p.muted)
                    }
                    if (member.birthdayMmDd.isNotBlank()) {
                        GoldyGlassBadge("Bday ${member.birthdayMmDd}")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { bridge.placePhoneCall(member.phone) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                    ) {
                        Icon(Icons.Rounded.Call, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Call", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            bridge.openWhatsAppChat(member.phone, "Hi ${member.name}, thinking of you! Hope you are doing well today.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, LocalGoldyPalette.current.ink)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Chat, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("WhatsApp", fontSize = 12.sp, color = LocalGoldyPalette.current.text)
                    }
                }
            }
        }

        // Scheduled WhatsApp & Voice Greetings
        if (familyList.isNotEmpty()) SmokedGlassCard(cornerRadius = 22.dp, borderBrush = p.accentBrush) {
            Text("WhatsApp greetings", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            Text("Prepare a draft in ${selectedLang.nativeName}. You choose when to send it.", fontSize = 13.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                familyList.forEach { member ->
                    SelectPill(member.name, selectedMember == member, onClick = {
                        if (playingGreeting) bridge.stopAudio()
                        playingGreeting = false
                        selectedMember = member
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Daily Check-in", "Good Morning", "Birthday", "Festival", "Reached Safely").forEach { oc ->
                    SelectPill(oc, occasion == oc, onClick = {
                        if (playingGreeting) bridge.stopAudio()
                        playingGreeting = false
                        occasion = oc
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ReminderSlot.EveningGreeting, ReminderSlot.TomorrowGreeting, ReminderSlot.SundayGreeting).forEach { time ->
                    SelectPill(time.label, slot == time, onClick = { slot = time })
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val m = selectedMember ?: return@Button
                    val forOccasion = occasion
                    busyDraft = true
                    scope.launch {
                        val res = repo.composeFamilyGreeting(m.name, m.relation, forOccasion, selectedLang.code)
                        ensureActive()
                        busyDraft = false
                        if (selectedMember != m || forOccasion != occasion) return@launch
                        draftMsg = res.messageText
                        draftAudio = res.audioBase64
                        res.audioBase64?.let { bridge.playBase64Wav(it); playingGreeting = true }
                    }
                },
                enabled = !busyDraft && selectedMember != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) {
                if (busyDraft) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
                else Text("Write greeting", fontWeight = FontWeight.Bold)
            }

            if (draftMsg.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(draftMsg, fontSize = 14.sp, lineHeight = 20.sp, color = LocalGoldyPalette.current.text)
                draftAudio?.let { wav ->
                    Spacer(Modifier.height(8.dp))
                    BulbulWaveformPill("Voice Greeting Preview", playingGreeting, LocalGoldyPalette.current.live, onTogglePlay = {
                        if (playingGreeting) { bridge.stopAudio(); playingGreeting = false }
                        else { bridge.playBase64Wav(wav); playingGreeting = true }
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val m = selectedMember ?: return@OutlinedButton
                            val plan = slot.plan()
                            val greeting = ScheduledGreetingItem("gr-${scheduledGreetings.size + 1}", m.name, m.phone, occasion, draftMsg, plan.label, false)
                            scheduledGreetings.add(0, greeting)
                            bridge.scheduleLocalReminder(50_000 + scheduledGreetings.size, "Family greeting", "Open Family to review your draft.", plan.delayMinutes)
                            onFeedback("Saved for ${plan.label}.")
                            draftMsg = ""
                            if (playingGreeting) bridge.stopAudio()
                            playingGreeting = false
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
                    ) { Text("Remind me", fontSize = 12.sp, color = p.text) }
                    Button(
                        onClick = {
                            val m = selectedMember ?: return@Button
                            bridge.openWhatsAppChat(m.phone, draftMsg)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                    ) { Text("WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }

            Spacer(Modifier.height(12.dp))
            scheduledGreetings.forEach { g ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = p.surfaceSubtle,
                    border = BorderStroke(1.dp, p.border)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Schedule, null, tint = p.ink, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${g.contactName} · ${g.scheduledLabel}", style = queueNumbers, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
                            Text(g.messageText, fontSize = 13.sp, color = p.muted)
                        }
                        Text(
                            "Open",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            modifier = Modifier.goldyClick { bridge.openWhatsAppChat(g.phone, g.messageText) }.padding(horizontal = 8.dp, vertical = 16.dp)
                        )
                    }
                }
            }
        }

        // Busy Hands Call Assistant & Scam Shield
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                Text("Call assistant", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Text("Preview a short reply for when you’re busy. Keep verification codes private.", fontSize = 13.sp, lineHeight = 19.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (bridge.isAndroid) OutlinedButton(
                    onClick = { bridge.requestCallScreeningRole() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
                ) {
                    Text(if (bridge.isCallScreeningEnabled()) "Active" else "Set up", fontSize = 12.sp, color = p.text)
                }
                Button(
                    onClick = {
                        busyRelayCheck = true
                        scope.launch {
                            runCatching {
                                legacyRepo.runCallBusyRelay("Caller", "Can you talk now?", "I'm busy right now. I'll call you back soon.", selectedLang.code)
                            }.onSuccess { res ->
                                val (safeReply, blocked) = CommandSafety.redactOtp(res.relaySpokenToCaller)
                                busyRelayResult = if (blocked) "Preview paused to keep a private code safe." else safeReply
                                if (!blocked) res.audioBase64?.let { bridge.playBase64Wav(it) }
                            }.onFailure { busyRelayResult = "Preview unavailable. Try again later." }
                            busyRelayCheck = false
                        }
                    },
                    enabled = !busyRelayCheck,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                ) {
                    if (busyRelayCheck) FourPetalThinkingSpinner(size = 16.dp, color = LocalGoldyPalette.current.onInk)
                    else Text("Preview", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (busyRelayResult != null) {
                Spacer(Modifier.height(8.dp))
                Text(busyRelayResult!!, fontSize = 12.sp, color = LocalGoldyPalette.current.text, lineHeight = 18.sp)
            }
        }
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
    val allPlatforms = remember { listOf("LinkedIn", "X", "Instagram", "YouTube Shorts") }
    val pickedPlatforms = remember { mutableStateListOf("LinkedIn", "X") }
    var rawIdea by remember { mutableStateOf("") }
    var slot by remember { mutableStateOf<ReminderSlot?>(ReminderSlot.EveningPost) }
    var polished by remember { mutableStateOf("") }
    var bestTip by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var queueTab by remember { mutableStateOf("scheduled") }
    val posts = rememberAccountList(bridge, "posts", SocialBufferItem.serializer())

    val filtered = remember(queueTab, posts.size, posts.map { it.status }) {
        posts.filter { it.status == queueTab }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Post", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.text)
        Text("Draft an idea or set a reminder. You choose what to share.", fontSize = 13.sp, color = p.muted)

        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.accentBrush) {
            Text("New draft", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allPlatforms.forEach { p ->
                    val on = pickedPlatforms.contains(p)
                    SelectPill(p, on, onClick = {
                        if (busy) return@SelectPill
                        if (on && pickedPlatforms.size > 1) pickedPlatforms.remove(p)
                        else if (!on) pickedPlatforms.add(p)
                        polished = ""
                        bestTip = ""
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = rawIdea,
                onValueChange = {
                    rawIdea = it.take(4000)
                    polished = ""
                    bestTip = ""
                },
                readOnly = busy,
                placeholder = { Text("What’s on your mind?", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = famFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ReminderSlot.EveningPost, ReminderSlot.TomorrowPost, ReminderSlot.ThursdayPost, null).forEach { time ->
                    SelectPill(time?.label ?: "Save as idea", slot == time, onClick = { slot = time })
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val ideaText = rawIdea.trim()
                    if (CommandSafety.redactOtp(ideaText).second) {
                        onFeedback("Remove verification codes before preparing this post.")
                        return@Button
                    }
                    busy = true
                    scope.launch {
                        val res = repo.composeBufferPost(ideaText, pickedPlatforms.joinToString(","), profile.roleAmbition, selectedLang.code)
                        ensureActive()
                        val prepared = res.polishedContent.ifBlank { ideaText }
                        polished = if (CommandSafety.redactOtp(prepared).second) ideaText else prepared
                        bestTip = res.bestTimeTip
                        busy = false
                        if (!res.ok) onFeedback("Using your original draft while editing is unavailable.")
                    }
                },
                enabled = !busy && rawIdea.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) {
                if (busy) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
                else Text("Polish draft", fontWeight = FontWeight.Bold)
            }

            if (polished.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(polished, fontSize = 13.sp, lineHeight = 19.sp, color = LocalGoldyPalette.current.text)
                if (bestTip.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(bestTip, fontSize = 11.sp, color = LocalGoldyPalette.current.muted)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val plan = slot?.plan()
                            val st = if (plan == null) "idea" else "scheduled"
                            posts.add(0, SocialBufferItem("ps-${posts.size + 1}", pickedPlatforms.joinToString(", "), polished, plan?.label.orEmpty(), st))
                            if (plan != null) {
                                bridge.scheduleLocalReminder(60_000 + posts.size, "Post reminder", "Open Post to review your draft.", plan.delayMinutes)
                            }
                            rawIdea = ""
                            polished = ""
                            queueTab = st
                            onFeedback(if (plan != null) "Queued for ${plan.label}." else "Saved to Ideas.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                    ) { Text(if (slot == null) "Save idea" else "Queue", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { bridge.shareText(polished) },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
                    ) { Text("Share", fontSize = 12.sp, color = p.text) }
                }
            }
        }

        // Queue Tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            SelectPill("Queue (${posts.count { it.status == "scheduled" }})", queueTab == "scheduled", { queueTab = "scheduled" })
            SelectPill("Ideas (${posts.count { it.status == "idea" }})", queueTab == "idea", { queueTab = "idea" })
            SelectPill("Posted (${posts.count { it.status == "published" }})", queueTab == "published", { queueTab = "published" })
        }

        if (filtered.isEmpty()) {
            SmokedGlassCard(cornerRadius = 18.dp) {
                Text(when (queueTab) {
                    "scheduled" -> "Your queue is empty. Pick a time above to save a draft for later."
                    "idea" -> "Choose “Save as idea” above to keep a draft without a deadline."
                    else -> "Drafts you mark as posted will appear here."
                }, fontSize = 13.sp, lineHeight = 19.sp, color = p.muted)
            }
        } else {
            filtered.forEach { item ->
                SmokedGlassCard(cornerRadius = 20.dp) {
                    Text(item.platforms, fontSize = 13.sp, color = p.text, fontWeight = FontWeight.SemiBold)
                    if (item.scheduledSlot.isNotBlank()) {
                        Text(item.scheduledSlot, style = queueNumbers, fontSize = 13.sp, color = p.muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(item.content, fontSize = 13.sp, lineHeight = 19.sp, color = LocalGoldyPalette.current.text)
                    if (item.status != "published") {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Button(
                                onClick = { bridge.shareText(item.content) },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val i = posts.indexOfFirst { it.id == item.id }
                                    if (i >= 0) posts[i] = item.copy(status = "published", scheduledSlot = "")
                                },
                                border = BorderStroke(1.dp, p.border)
                            ) { Text("Mark posted", fontSize = 12.sp, color = p.text) }
                            if (item.status == "idea") {
                                OutlinedButton(
                                    onClick = {
                                        val i = posts.indexOfFirst { it.id == item.id }
                                        if (i < 0) return@OutlinedButton
                                        val plan = ReminderSlot.TomorrowPost.plan()
                                        posts[i] = item.copy(status = "scheduled", scheduledSlot = plan.label)
                                        val reminderId = 60_000 + (item.id.removePrefix("ps-").toIntOrNull() ?: i + 1)
                                        bridge.scheduleLocalReminder(reminderId, "Post reminder", "Open Post to review your draft.", plan.delayMinutes)
                                        queueTab = "scheduled"
                                        onFeedback("Queued for ${plan.label}.")
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
                                ) {
                                    Icon(Icons.Rounded.Alarm, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tomorrow 9 am", fontSize = 12.sp, color = p.text)
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = p.ink, modifier = Modifier.size(16.dp))
                            Text("Posted", fontSize = 12.sp, color = p.muted, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
