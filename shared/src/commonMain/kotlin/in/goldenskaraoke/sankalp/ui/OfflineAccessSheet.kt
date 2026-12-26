package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge

internal object EmergencyCard {
    val numbers = listOf("Emergency" to "112", "Ambulance" to "108", "Police" to "100")
    private val group = Regex("""(?:A|B|AB|O)[+-]""")
    private val phone = Regex("""(?:\+[1-9][0-9]{6,14}|[0-9]{7,15})""")

    fun key(owner: String) = if (owner.isBlank()) null else "emergency_card_v1_$owner"

    fun blood(raw: String) = raw.trim().uppercase().replace('−', '-')
        .takeIf { it.isEmpty() || group.matches(it) }

    fun number(raw: String): String? {
        if (raw.isBlank()) return ""
        val normalized = buildString {
            for (c in raw) when (c) {
                ' ', '(', ')', '-' -> continue
                '+' -> append(c)
                else -> append(c.digitToIntOrNull() ?: return null)
            }
        }
        return normalized.takeIf { phone.matches(it) && it.any { c -> c in '1'..'9' } && !CommandSafety.isEmergencyNumber(it) }
    }

    // Both values are validated before storage. Neither allows the separator or dialler controls.
    fun encode(group: String, contact: String): String? {
        val blood = blood(group) ?: return null
        val digits = number(contact) ?: return null
        return if (blood.isEmpty() && digits.isEmpty()) "" else "$blood|$digits"
    }

    fun decode(value: String): Pair<String, String> {
        if ('|' !in value) return "" to ""
        val blood = value.substringBefore('|')
        val digits = value.substringAfter('|')
        return if (encode(blood, digits) == value) blood to digits else "" to ""
    }
}

internal object TravelPhrases {
    val prompts = listOf("Please help me.", "Where is the bus stop?", "I need drinking water.", "Please speak slowly.", "Thank you.")
    val translations = linkedMapOf(
        "hi-IN" to listOf("कृपया मेरी मदद कीजिए।", "बस स्टॉप कहाँ है?", "मुझे पीने का पानी चाहिए।", "कृपया धीरे बोलिए।", "धन्यवाद।"),
        "bn-IN" to listOf("দয়া করে আমাকে সাহায্য করুন।", "বাস স্টপ কোথায়?", "আমার খাওয়ার জল দরকার।", "দয়া করে ধীরে বলুন।", "ধন্যবাদ।"),
        "ta-IN" to listOf("தயவுசெய்து எனக்கு உதவுங்கள்.", "பேருந்து நிறுத்தம் எங்கே?", "எனக்குக் குடிநீர் வேண்டும்.", "தயவுசெய்து மெதுவாகப் பேசுங்கள்.", "நன்றி."),
        "te-IN" to listOf("దయచేసి నాకు సహాయం చేయండి.", "బస్ స్టాప్ ఎక్కడ ఉంది?", "నాకు తాగునీరు కావాలి.", "దయచేసి నెమ్మదిగా మాట్లాడండి.", "ధన్యవాదాలు."),
        "mr-IN" to listOf("कृपया मला मदत करा.", "बस थांबा कुठे आहे?", "मला पिण्याचे पाणी हवे आहे.", "कृपया हळू बोला.", "धन्यवाद."),
        "gu-IN" to listOf("કૃપા કરીને મને મદદ કરો.", "બસ સ્ટોપ ક્યાં છે?", "મને પીવાનું પાણી જોઈએ છે.", "કૃપા કરીને ધીમે બોલો.", "આભાર."),
        "kn-IN" to listOf("ದಯವಿಟ್ಟು ನನಗೆ ಸಹಾಯ ಮಾಡಿ.", "ಬಸ್ ನಿಲ್ದಾಣ ಎಲ್ಲಿದೆ?", "ನನಗೆ ಕುಡಿಯುವ ನೀರು ಬೇಕು.", "ದಯವಿಟ್ಟು ನಿಧಾನವಾಗಿ ಮಾತನಾಡಿ.", "ಧನ್ಯವಾದಗಳು."),
        "ml-IN" to listOf("ദയവായി എന്നെ സഹായിക്കൂ.", "ബസ് സ്റ്റോപ്പ് എവിടെയാണ്?", "എനിക്ക് കുടിവെള്ളം വേണം.", "ദയവായി പതുക്കെ സംസാരിക്കൂ.", "നന്ദി."),
        "pa-IN" to listOf("ਕਿਰਪਾ ਕਰਕੇ ਮੇਰੀ ਮਦਦ ਕਰੋ।", "ਬੱਸ ਸਟਾਪ ਕਿੱਥੇ ਹੈ?", "ਮੈਨੂੰ ਪੀਣ ਲਈ ਪਾਣੀ ਚਾਹੀਦਾ ਹੈ।", "ਕਿਰਪਾ ਕਰਕੇ ਹੌਲੀ ਬੋਲੋ।", "ਧੰਨਵਾਦ।"),
        "od-IN" to listOf("ଦୟାକରି ମୋତେ ସାହାଯ୍ୟ କରନ୍ତୁ।", "ବସ୍ ଷ୍ଟପ୍ କେଉଁଠି ଅଛି?", "ମୋତେ ପିଇବା ପାଣି ଦରକାର।", "ଦୟାକରି ଧୀରେ କୁହନ୍ତୁ।", "ଧନ୍ୟବାଦ।"),
        "as-IN" to listOf("অনুগ্ৰহ কৰি মোক সহায় কৰক।", "বাছ আস্থান ক’ত?", "মোক খোৱা পানী লাগে।", "অনুগ্ৰহ কৰি লাহে লাহে কওক।", "ধন্যবাদ।"),
        "ur-IN" to listOf("براہِ کرم میری مدد کریں۔", "بس اسٹاپ کہاں ہے؟", "مجھے پینے کا پانی چاہیے۔", "براہِ کرم آہستہ بولیں۔", "شکریہ۔")
    )

    fun choose(id: String): String {
        val code = id.take(5).replace("or-IN", "od-IN")
        return code.takeIf { it in translations } ?: "hi-IN"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineAccessSheet(
    bridge: PlatformBridge,
    initialPhrasebook: Boolean = false,
    onDismiss: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val owner = remember(bridge) { bridge.getLocalPref("auth_user_id") }
    val key = EmergencyCard.key(owner)
    var large by remember(owner) { mutableStateOf(key != null && bridge.getLocalPref("large_$key") == "1") }
    var phrases by remember(initialPhrasebook) { mutableStateOf(initialPhrasebook) }
    val size = if (large) 20.sp else 16.sp
    val emergencyScroll = rememberScrollState()
    val travelScroll = rememberScrollState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = p.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(if (phrases) travelScroll else emergencyScroll)
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Offline help", Modifier.weight(1f), fontSize = if (large) 28.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold, color = p.text)
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Close", fontSize = size, color = p.text)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccessChoice("Emergency", !phrases, large, Modifier.weight(1f)) { phrases = false }
                AccessChoice("Phrasebook", phrases, large, Modifier.weight(1f)) { phrases = true }
            }
            TextButton(onClick = {
                large = !large
                if (key != null) bridge.setLocalPref("large_$key", if (large) "1" else "")
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (large) "Use standard text" else "Use larger text", fontSize = size, color = p.text)
            }
            if (phrases) {
                Phrasebook(bridge, key, large)
            } else {
                Text("India · Choose a number, then confirm the call on your phone.", color = p.muted, fontSize = size)
                EmergencyCard.numbers.forEach { (label, number) ->
                    DialChoice(label, number, large, primary = number == "112") { bridge.placePhoneCall(number) }
                }
                if (key != null) PersonalCard(bridge, key, large)
                else Text("Sign in to save a personal card.", color = p.muted, fontSize = size)
            }
        }
    }
}

@Composable
private fun DialChoice(label: String, number: String, large: Boolean, primary: Boolean, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    val color = if (primary) p.onInk else p.text
    Surface(onClick = onClick, color = if (primary) p.ink else p.surfaceSubtle,
        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = if (large) 20.sp else 16.sp, color = color)
            Text(number, fontSize = if (large) 28.sp else 22.sp, fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum"), color = color)
        }
    }
}

@Composable
private fun PersonalCard(bridge: PlatformBridge, key: String, large: Boolean) {
    val p = LocalGoldyPalette.current
    val size = if (large) 20.sp else 16.sp
    var saved by remember(key) { mutableStateOf(EmergencyCard.decode(bridge.getLocalPref(key))) }
    var group by remember(key) { mutableStateOf(saved.first) }
    var phone by remember(key) { mutableStateOf(saved.second) }
    var feedback by remember(key) { mutableStateOf("") }
    val badGroup = EmergencyCard.blood(group) == null
    val badNumber = EmergencyCard.number(phone) == null
    val style = TextStyle(fontSize = size, fontFeatureSettings = "tnum")
    Text("My emergency card", Modifier.padding(top = 16.dp), fontSize = if (large) 24.sp else 20.sp,
        fontWeight = FontWeight.SemiBold, color = p.text)
    Text("Saved on this device. Leave unknown details blank.", fontSize = size, color = p.muted)
    OutlinedTextField(value = group, onValueChange = { group = it; feedback = "" },
        modifier = Modifier.fillMaxWidth(), label = { Text("Blood group") }, textStyle = style,
        singleLine = true, colors = goldyFieldColors(), isError = badGroup, shape = RoundedCornerShape(16.dp))
    if (badGroup) Text("Use A, B, AB or O followed by + or −.", fontSize = size, color = p.text)
    OutlinedTextField(value = phone, onValueChange = { phone = it; feedback = "" },
        modifier = Modifier.fillMaxWidth(), label = { Text("Emergency contact") }, textStyle = style,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        singleLine = true, colors = goldyFieldColors(), isError = badNumber, shape = RoundedCornerShape(16.dp))
    if (badNumber) Text("Enter a phone number with 7–15 digits.", fontSize = size, color = p.text)
    val newCard = EmergencyCard.encode(group, phone)
    if (newCard != null && EmergencyCard.decode(newCard) != saved) {
        Button(onClick = {
            if (key == EmergencyCard.key(bridge.getLocalPref("auth_user_id"))) {
                bridge.setLocalPref(key, newCard)
                if (bridge.getLocalPref(key) == newCard) {
                    saved = EmergencyCard.decode(newCard)
                    group = saved.first
                    phone = saved.second
                    feedback = if (newCard.isEmpty()) "Card cleared." else "Card saved."
                } else feedback = "Couldn’t save this card."
            } else feedback = "Reopen this sheet to edit the current account."
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (newCard.isEmpty()) "Clear card" else "Save card", fontSize = size)
        }
    }
    if (feedback.isNotBlank()) Text(feedback, color = p.text, fontSize = size)
    if (saved.second.isNotBlank() && EmergencyCard.number(phone) == saved.second) {
        Button(onClick = {
            if (key == EmergencyCard.key(bridge.getLocalPref("auth_user_id"))) bridge.placePhoneCall(saved.second)
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Open contact in phone", fontSize = size) }
    }
}

@Composable
private fun AccessChoice(label: String, active: Boolean, large: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    Surface(onClick = onClick, color = if (active) p.ink else p.surfaceSubtle, shape = RoundedCornerShape(24.dp),
        modifier = modifier.heightIn(min = 48.dp).semantics { selected = active; role = Role.Tab }) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 12.dp), textAlign = TextAlign.Center,
            fontSize = if (large) 19.sp else 15.sp, fontWeight = FontWeight.Medium, color = if (active) p.onInk else p.text)
    }
}

@Composable
private fun Phrasebook(bridge: PlatformBridge, key: String?, large: Boolean) {
    val p = LocalGoldyPalette.current
    var locale by remember(key) {
        val selected = bridge.getLocalPref("selected_lang_option_id")
        mutableStateOf(TravelPhrases.choose(if (key == null) selected else bridge.getLocalPref("lang_$key", selected)))
    }
    val language = LanguageAndVoiceCatalog.findLanguage(locale)
    val size = if (large) 20.sp else 16.sp
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TravelPhrases.translations.keys.forEach { code ->
            AccessChoice(LanguageAndVoiceCatalog.findLanguage(code).englishName, code == locale, large, Modifier) {
                locale = code
                if (key != null) bridge.setLocalPref("lang_$key", code)
            }
        }
    }
    Text(language.nativeName, Modifier.padding(vertical = 8.dp), color = p.text, fontWeight = FontWeight.SemiBold,
        fontSize = if (large) 26.sp else 21.sp)
    TravelPhrases.translations.getValue(locale).forEachIndexed { index, value ->
        SmokedGlassCard(cornerRadius = 16.dp) {
            Text(TravelPhrases.prompts[index], fontSize = size, color = p.muted)
            Text(value, Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = if (large) 26.sp else 20.sp,
                lineHeight = if (large) 40.sp else 32.sp, color = p.text, textAlign = if (language.isRtl) TextAlign.Right else TextAlign.Start,
                style = TextStyle(textDirection = if (language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
        }
    }
}
