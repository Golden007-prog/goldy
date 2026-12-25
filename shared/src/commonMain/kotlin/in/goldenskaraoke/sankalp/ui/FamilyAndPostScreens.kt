package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.ScheduledGreetingItem
import `in`.goldenskaraoke.sankalp.model.SocialBufferItem
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch

@Composable
private fun famFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldyTokens.AuraCyan,
    unfocusedBorderColor = GoldyTokens.HairlineBorder,
    focusedTextColor = GoldyTokens.TextPrimary,
    unfocusedTextColor = GoldyTokens.TextPrimary,
    focusedLabelColor = GoldyTokens.AuraCyan,
    unfocusedLabelColor = GoldyTokens.TextMuted,
    cursorColor = GoldyTokens.AuraCyan,
    focusedContainerColor = Color(0x550E1320),
    unfocusedContainerColor = Color(0x330E1320)
)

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
    val scope = rememberCoroutineScope()
    var showAddForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newRelation by remember { mutableStateOf("Sister") }
    var newPhone by remember { mutableStateOf("") }

    var selectedMember by remember(familyList) { mutableStateOf(familyList.firstOrNull()) }
    var occasion by remember { mutableStateOf("Daily Check-in") }
    var slotLabel by remember { mutableStateOf("Tonight 8:30 PM") }
    var draftMsg by remember { mutableStateOf("") }
    var draftAudio by remember { mutableStateOf<String?>(null) }
    var busyDraft by remember { mutableStateOf(false) }
    var busyRelayResult by remember { mutableStateOf<String?>(null) }
    var busyRelayCheck by remember { mutableStateOf(false) }
    var playingGreeting by remember { mutableStateOf(false) }
    val scheduledGreetings = remember {
        mutableStateListOf(
            ScheduledGreetingItem("gr-1", "Maa", "+919800000001", "Daily Check-in", "नमस्ते माँ, आशा है आप ठीक हैं। आज शाम को आराम से कॉल करूँगा।", "Tonight 8:30 PM", false)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Call Family More", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Text("Hands-free calling, scheduled WhatsApp greetings, and polite busy replies.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            }
            OutlinedButton(
                onClick = { showAddForm = !showAddForm },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
            ) {
                Icon(Icons.Rounded.Add, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(16.dp))
                Text("Add", fontSize = 12.sp, color = GoldyTokens.TextPrimary)
            }
        }

        if (showAddForm) {
            SmokedGlassCard(cornerRadius = 22.dp) {
                Text("Add Family Member", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = famFieldColors())
                    OutlinedTextField(value = newRelation, onValueChange = { newRelation = it }, label = { Text("Relation") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = famFieldColors())
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newPhone,
                    onValueChange = { newPhone = it },
                    label = { Text("Phone / WhatsApp") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = famFieldColors()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (newName.isNotBlank() && newPhone.filter { it.isDigit() }.length >= 10) {
                            val member = FamilyContact("fm-${familyList.size + 1}", newName.trim(), newRelation.trim(), newPhone.trim(), selectedLang.code, "", "Added today")
                            onAddFamilyContact(member)
                            scope.launch { repo.syncFamilyContactToCloud(member.name, member.relation, member.phone, member.preferredLocale, "") }
                            newName = ""; newPhone = ""; showAddForm = false
                            onFeedback("${member.name} added to your Family Circle.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                ) { Text("Save Contact", fontWeight = FontWeight.Bold) }
            }
        }

        // Family Cards with 1-Tap Dial & WhatsApp
        familyList.forEach { member ->
            SmokedGlassCard(cornerRadius = 22.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(GoldyTokens.PrismEmerald.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(member.name.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PrismEmerald)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(member.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                        Text("${member.relation} · Last call: ${member.lastCalledNote}", fontSize = 12.sp, color = GoldyTokens.TextMuted, maxLines = 1)
                    }
                    if (member.birthdayMmDd.isNotBlank()) {
                        GoldyGlassBadge("Bday ${member.birthdayMmDd}", GoldyTokens.AuraGold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { bridge.placePhoneCall(member.phone) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                    ) {
                        Icon(Icons.Rounded.Call, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Call Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            bridge.openWhatsAppChat(member.phone, "Hi ${member.name}, thinking of you! Hope you are doing well today.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GoldyTokens.AuraCyan)
                    ) {
                        Icon(Icons.Rounded.Chat, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("WhatsApp", fontSize = 12.sp, color = GoldyTokens.TextPrimary)
                    }
                }
            }
        }

        // Scheduled WhatsApp & Voice Greetings
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Text("Schedule a WhatsApp Greeting", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            Text("Goldy writes a warm message in their mother tongue and reminds you at the exact slot.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                familyList.forEach { member ->
                    SelectPill(member.name, selectedMember?.id == member.id, onClick = { selectedMember = member })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Daily Check-in", "Good Morning", "Birthday", "Festival", "Reached Safely").forEach { oc ->
                    SelectPill(oc, occasion == oc, onClick = { occasion = oc })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Tonight 8:30 PM", "Tomorrow 7:30 AM", "Sunday Morning").forEach { sl ->
                    SelectPill(sl, slotLabel == sl, onClick = { slotLabel = sl })
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val m = selectedMember ?: return@Button
                    busyDraft = true
                    scope.launch {
                        val res = repo.composeFamilyGreeting(m.name, m.relation, occasion, selectedLang.code)
                        draftMsg = res.messageText
                        draftAudio = res.audioBase64
                        res.audioBase64?.let { bridge.playBase64Wav(it); playingGreeting = true }
                        busyDraft = false
                    }
                },
                enabled = !busyDraft,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
            ) {
                if (busyDraft) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
                else Text("Write Warm Greeting (${selectedLang.nativeName})", fontWeight = FontWeight.Bold)
            }

            if (draftMsg.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(draftMsg, fontSize = 14.sp, lineHeight = 20.sp, color = GoldyTokens.TextPrimary)
                draftAudio?.let { wav ->
                    Spacer(Modifier.height(8.dp))
                    BulbulWaveformPill("Voice Greeting Preview", playingGreeting, GoldyTokens.PrismEmerald, onTogglePlay = {
                        if (playingGreeting) { bridge.stopAudio(); playingGreeting = false }
                        else { bridge.playBase64Wav(wav); playingGreeting = true }
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val m = selectedMember ?: return@OutlinedButton
                            scheduledGreetings.add(0, ScheduledGreetingItem("gr-${scheduledGreetings.size + 1}", m.name, m.phone, occasion, draftMsg, slotLabel, false))
                            bridge.scheduleLocalReminder(501 + scheduledGreetings.size, "Send Greeting to ${m.name}", draftMsg, 1)
                            onFeedback("Scheduled for $slotLabel with reminder.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GoldyTokens.AuraGold)
                    ) { Text("Schedule Slot", fontSize = 12.sp, color = GoldyTokens.AuraGold) }
                    Button(
                        onClick = {
                            val m = selectedMember ?: return@Button
                            bridge.openWhatsAppChat(m.phone, draftMsg)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                    ) { Text("Send in WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }

            Spacer(Modifier.height(12.dp))
            scheduledGreetings.forEach { g ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x55141B2D),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBorder)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Schedule, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${g.contactName} · ${g.scheduledLabel}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            Text(g.messageText, fontSize = 11.sp, color = GoldyTokens.TextMuted, maxLines = 2)
                        }
                        Text(
                            "Send",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldyTokens.PrismEmerald,
                            modifier = Modifier.clickable { bridge.openWhatsAppChat(g.phone, g.messageText) }
                        )
                    }
                }
            }
        }

        // Busy Hands Call Assistant & Scam Shield
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
                Text("Busy Hands Call Assistant", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text("When driving, cooking, or in a meeting, Goldy answers politely in the caller's language and blocks banking OTP scams.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { bridge.requestCallScreeningRole() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                ) {
                    Text(if (bridge.isCallScreeningEnabled()) "Active on Phone" else "Turn On Assistant", fontSize = 12.sp, color = GoldyTokens.TextPrimary)
                }
                Button(
                    onClick = {
                        busyRelayCheck = true
                        scope.launch {
                            runCatching {
                                legacyRepo.runCallBusyRelay("Maa", "Hii, kothay acho? Ektu kotha chilo.", "I am driving right now and will call back in 15 minutes.", selectedLang.code)
                            }.onSuccess { res ->
                                busyRelayResult = "Reply spoken (${res.detectedCallerLang}): ${res.relaySpokenToCaller}"
                                res.audioBase64?.let { bridge.playBase64Wav(it) }
                            }
                            busyRelayCheck = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold, contentColor = GoldyTokens.ObsidianBg)
                ) {
                    if (busyRelayCheck) FourPetalThinkingSpinner(size = 16.dp, color = GoldyTokens.ObsidianBg)
                    else Text("Hear Preview", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (busyRelayResult != null) {
                Spacer(Modifier.height(8.dp))
                Text(busyRelayResult!!, fontSize = 12.sp, color = GoldyTokens.TextPrimary, lineHeight = 18.sp)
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
    val scope = rememberCoroutineScope()
    val allPlatforms = remember { listOf("LinkedIn", "X", "Instagram", "YouTube Shorts") }
    val pickedPlatforms = remember { mutableStateListOf("LinkedIn", "X") }
    var rawIdea by remember { mutableStateOf("") }
    var slot by remember { mutableStateOf("Today 6:30 PM") }
    var polished by remember { mutableStateOf("") }
    var bestTip by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var queueTab by remember { mutableStateOf("scheduled") }
    val posts = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_POSTS.toTypedArray()) }

    val filtered = remember(queueTab, posts.size, posts.map { it.status }) {
        posts.filter { it.status == queueTab }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Post More Online", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        Text("Capture quick thoughts, polish them in seconds, and queue them cleanly like Buffer.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Text("Compose & Queue", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                allPlatforms.forEach { p ->
                    val on = pickedPlatforms.contains(p)
                    SelectPill(p, on, onClick = {
                        if (on && pickedPlatforms.size > 1) pickedPlatforms.remove(p)
                        else if (!on) pickedPlatforms.add(p)
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = rawIdea,
                onValueChange = { rawIdea = it },
                placeholder = { Text("Share what you learned, built, or achieved today...") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = famFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Today 6:30 PM", "Tomorrow 9:00 AM", "Thu 12:30 PM", "Save as Idea").forEach { sl ->
                    SelectPill(sl, slot == sl, onClick = { slot = sl })
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val ideaText = rawIdea.trim().ifBlank { "Shared a quick update from my daily learning & fitness routine." }
                    busy = true
                    scope.launch {
                        val res = repo.composeBufferPost(ideaText, pickedPlatforms.joinToString(","), profile.roleAmbition, selectedLang.code)
                        polished = res.polishedContent
                        bestTip = res.bestTimeTip
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
            ) {
                if (busy) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
                else Text("Polish for Queue", fontWeight = FontWeight.Bold)
            }

            if (polished.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(polished, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
                if (bestTip.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(bestTip, fontSize = 11.sp, color = GoldyTokens.AuraGold)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val st = if (slot == "Save as Idea") "idea" else "scheduled"
                            posts.add(0, SocialBufferItem("ps-${posts.size + 1}", pickedPlatforms.joinToString(","), polished, slot, st))
                            if (st == "scheduled") {
                                bridge.scheduleLocalReminder(601 + posts.size, "Time to Post (${pickedPlatforms.joinToString(",")})", polished.take(90), 1)
                            }
                            rawIdea = ""; polished = ""; queueTab = st
                            onFeedback(if (st == "scheduled") "Added to your queue for $slot." else "Saved to your Ideas.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                    ) { Text(if (slot == "Save as Idea") "Save Idea" else "Add to Queue", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { bridge.shareText(polished) },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                    ) { Text("Post Now", fontSize = 12.sp, color = GoldyTokens.TextPrimary) }
                }
            }
        }

        // Queue Tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SelectPill("Queue (${posts.count { it.status == "scheduled" }})", queueTab == "scheduled", { queueTab = "scheduled" }, Modifier.weight(1f))
            SelectPill("Ideas (${posts.count { it.status == "idea" }})", queueTab == "idea", { queueTab = "idea" }, Modifier.weight(1f))
            SelectPill("Sent (${posts.count { it.status == "published" }})", queueTab == "published", { queueTab = "published" }, Modifier.weight(1f))
        }

        if (filtered.isEmpty()) {
            SmokedGlassCard(cornerRadius = 18.dp) {
                Text("Nothing here yet. Draft a thought above to keep your posting rhythm effortless.", fontSize = 13.sp, color = GoldyTokens.TextMuted)
            }
        } else {
            filtered.forEach { item ->
                SmokedGlassCard(cornerRadius = 20.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        GoldyGlassBadge(item.platforms, GoldyTokens.AuraCyan)
                        Text(item.scheduledSlot, fontSize = 11.sp, color = GoldyTokens.AuraGold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(item.content, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
                    if (item.status != "published") {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    bridge.shareText(item.content)
                                    val i = posts.indexOfFirst { it.id == item.id }
                                    if (i >= 0) posts[i] = item.copy(status = "published", scheduledSlot = "Published")
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                            ) {
                                Icon(Icons.Rounded.Send, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Publish Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            if (item.status == "idea") {
                                OutlinedButton(
                                    onClick = {
                                        val i = posts.indexOfFirst { it.id == item.id }
                                        if (i >= 0) posts[i] = item.copy(status = "scheduled", scheduledSlot = "Tomorrow 9:00 AM")
                                        onFeedback("Moved into your scheduled queue.")
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                                ) {
                                    Icon(Icons.Rounded.Alarm, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Queue", fontSize = 12.sp, color = GoldyTokens.TextPrimary)
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = GoldyTokens.PrismEmerald, modifier = Modifier.size(16.dp))
                            Text("Published", fontSize = 12.sp, color = GoldyTokens.PrismEmerald, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
