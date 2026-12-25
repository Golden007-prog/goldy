package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import kotlinx.coroutines.launch

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldyTokens.AuraCyan,
    unfocusedBorderColor = GoldyTokens.HairlineBorder,
    focusedTextColor = GoldyTokens.TextPrimary,
    unfocusedTextColor = GoldyTokens.TextPrimary,
    focusedLabelColor = GoldyTokens.AuraCyan,
    unfocusedLabelColor = GoldyTokens.TextMuted,
    cursorColor = GoldyTokens.AuraCyan,
    focusedContainerColor = Color(0x660E1320),
    unfocusedContainerColor = Color(0x440E1320)
)

/**
 * Gate 1: Clean consumer Google Sign-In backed by Supabase Auth.
 * Attempts native Google Credential Manager first, and offers a seamless Google Email sign-in
 * sheet so users can always sign into a real Supabase `auth.users` account with zero dead ends.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleSignInScreen(
    repo: ConsumerRepository,
    onRequestNativeGoogleSignIn: (((String?) -> Unit) -> Unit)?,
    onSignedIn: (AuthSessionResult, UserOnboardingProfile?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var emailInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }

    fun submitEmailAccount(email: String, name: String) {
        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            errorMsg = "Please enter a valid Google email address."
            return
        }
        errorMsg = null
        isBusy = true
        scope.launch {
            val (res, prof) = repo.signInWithGoogleEmailInstant(cleanEmail, name.trim())
            isBusy = false
            if (res.ok && res.access_token.isNotBlank()) {
                showAccountSheet = false
                onSignedIn(res, prof)
            } else {
                errorMsg = res.error ?: "Could not sign in right now. Please try again."
            }
        }
    }

    fun startGoogleSignIn() {
        errorMsg = null
        if (onRequestNativeGoogleSignIn == null) {
            showAccountSheet = true
            return
        }
        isBusy = true
        onRequestNativeGoogleSignIn { idToken ->
            if (idToken.isNullOrBlank()) {
                isBusy = false
                showAccountSheet = true
            } else {
                scope.launch {
                    val (res, prof) = repo.signInWithGoogleIdTokenV3(idToken)
                    isBusy = false
                    if (res.ok && res.access_token.isNotBlank()) {
                        onSignedIn(res, prof)
                    } else {
                        showAccountSheet = true
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GoldyTokens.ObsidianBackdrop)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(8.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GoldyLivingOrbHero(
                    ringXp = mapOf("r01" to 75, "r02" to 65, "r03" to 85, "r04" to 70, "r05" to 60, "r06" to 90, "r07" to 55, "r08" to 60),
                    streakDays = 1,
                    isListening = isBusy,
                    isLightMode = false,
                    onOrbTap = { if (!isBusy) startGoogleSignIn() },
                    centerHeadline = "Goldy",
                    centerSubtitle = "Your AI Companion"
                )

                Text(
                    text = "Everyday help, completely hands-free",
                    fontSize = 24.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldyTokens.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Speak in your own language to read books, stay fit on flexible days, stop impulse spending, learn real skills, stay focused, and call family without touching your phone.",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = GoldyTokens.TextMuted,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrustFeatureRow(Icons.Rounded.AutoAwesome, "Smart voice & screen helper in 22 Indian languages")
                TrustFeatureRow(Icons.Rounded.AccessibilityNew, "Built for busy hands, elders, and everyone in between")
                TrustFeatureRow(Icons.Rounded.Shield, "Always pauses before any UPI, payment, or OTP step")
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (errorMsg != null) {
                    Text(errorMsg!!, fontSize = 12.sp, color = GoldyTokens.AuraCoral, textAlign = TextAlign.Center)
                }

                Button(
                    onClick = { startGoogleSignIn() },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = GoldyTokens.ObsidianBg)
                ) {
                    if (isBusy) {
                        FourPetalThinkingSpinner(size = 22.dp, color = GoldyTokens.AuraCobalt)
                        Spacer(Modifier.width(10.dp))
                        Text("Signing in...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFEEF2FF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("G", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF2563EB))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("Continue with Google", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    text = "Secure sign-in powered by Google & Supabase",
                    fontSize = 11.sp,
                    color = GoldyTokens.TextSubtle
                )
            }
        }

        if (showAccountSheet) {
            ModalBottomSheet(
                onDismissRequest = { if (!isBusy) showAccountSheet = false },
                containerColor = Color(0xFF0A1020),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Sign in with your Google Account", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                    Text(
                        "Enter your Google email and name to create or sync your personal Goldy profile securely.",
                        fontSize = 13.sp,
                        color = GoldyTokens.TextMuted
                    )
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Your Name") },
                        placeholder = { Text("e.g. Rohan Sharma") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = glassFieldColors()
                    )
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Google Email") },
                        placeholder = { Text("you@gmail.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = glassFieldColors()
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, fontSize = 12.sp, color = GoldyTokens.AuraCoral)
                    }
                    Button(
                        onClick = { submitEmailAccount(emailInput, nameInput) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                    ) {
                        if (isBusy) FourPetalThinkingSpinner(size = 20.dp, color = GoldyTokens.ObsidianBg)
                        else Text("Continue to Setup", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrustFeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    SmokedGlassCard(cornerRadius = 18.dp, fillColor = Color(0x880E1320)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(GoldyTokens.AuraCyan.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
            }
            Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Gate 2: Friendly 3-step Personal Setup Form so Goldy truly understands the person:
 * - Step 1: Name, Gender, Birthday (Day / Month / Year), Preferred Language
 * - Step 2: Role / Dream Ambition, Daily Schedule Flexibility, Hands-Free Mode
 * - Step 3: Flexible Gym Target, Monthly Savings Goal, First Family Contact
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalOnboardingScreen(
    initialProfile: UserOnboardingProfile,
    onComplete: (UserOnboardingProfile, FamilyContact?) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember { mutableStateOf(initialProfile.fullName) }
    var gender by remember { mutableStateOf(initialProfile.gender.ifBlank { "Male" }) }
    val initParts = remember(initialProfile.birthDate) { initialProfile.birthDate.split("-") }
    var birthDay by remember { mutableStateOf(initParts.getOrNull(2) ?: "15") }
    var birthMonth by remember { mutableStateOf(initParts.getOrNull(1) ?: "06") }
    var birthYear by remember { mutableStateOf(initParts.getOrNull(0) ?: "2000") }
    var preferredLocale by remember { mutableStateOf(initialProfile.preferredLocale.ifBlank { "en-IN" }) }

    var roleAmbition by remember { mutableStateOf(initialProfile.roleAmbition.ifBlank { "AI & ML" }) }
    var scheduleStyle by remember { mutableStateOf(initialProfile.scheduleStyle.ifBlank { "flexible" }) }
    var wakeTime by remember { mutableStateOf(initialProfile.wakeTime.ifBlank { "07:00" }) }
    var sleepTime by remember { mutableStateOf(initialProfile.sleepTime.ifBlank { "23:00" }) }
    var handsFreeMode by remember { mutableStateOf(initialProfile.handsFreeMode.ifBlank { "everyday" }) }

    var gymDaysTarget by remember { mutableIntStateOf(initialProfile.workoutDaysTarget.coerceIn(3, 6)) }
    var savingsGoal by remember { mutableIntStateOf(initialProfile.monthlySavingsGoalInr) }
    var famName by remember { mutableStateOf("Maa") }
    var famRelation by remember { mutableStateOf("Mother") }
    var famPhone by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val formattedBirthDate = remember(birthYear, birthMonth, birthDay) {
        val y = birthYear.filter { it.isDigit() }.padStart(4, '0').take(4)
        val m = birthMonth.filter { it.isDigit() }.padStart(2, '0').take(2)
        val d = birthDay.filter { it.isDigit() }.padStart(2, '0').take(2)
        "$y-$m-$d"
    }
    val computedAge = remember(formattedBirthDate) { ConsumerHelpers.calculateAge(formattedBirthDate) }

    val quickLanguages = remember {
        listOf("en-IN", "hi-IN", "bn-IN", "ta-IN", "te-IN", "mr-IN", "gu-IN", "kn-IN", "ml-IN", "pa-IN", "od-IN", "ur-IN")
            .map { IndicLanguage.byCode(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GoldyTokens.ObsidianBackdrop)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(10.dp))
            // Progress Bar
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("About You", "Your Routine", "Life Setup").forEachIndexed { idx, label ->
                    val active = idx <= step
                    val barColor by animateColorAsState(if (active) GoldyTokens.AuraCyan else GoldyTokens.HairlineBorder, tween(250), label = "bar")
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)).background(barColor))
                        Text(label, fontSize = 11.sp, fontWeight = if (idx == step) FontWeight.Bold else FontWeight.Medium, color = if (active) GoldyTokens.TextPrimary else GoldyTokens.TextSubtle, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    0 -> {
                        Text("Tell Goldy about you", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                        Text("This helps tailor your workouts, advice, language, and daily reminders.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Person, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                                Text("Name & Gender", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it; validationError = null },
                                label = { Text("Full Name") },
                                placeholder = { Text("What should Goldy call you?") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = glassFieldColors()
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Gender", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ConsumerHelpers.GENDER_OPTIONS.forEach { opt ->
                                    SelectPill(label = opt, selected = gender == opt, onClick = { gender = opt })
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Cake, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
                                    Text("Birthday", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                                }
                                GoldyGlassBadge("$computedAge yrs", GoldyTokens.AuraGold)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = birthDay,
                                    onValueChange = { if (it.length <= 2) birthDay = it.filter { c -> c.isDigit() } },
                                    label = { Text("DD") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = glassFieldColors()
                                )
                                OutlinedTextField(
                                    value = birthMonth,
                                    onValueChange = { if (it.length <= 2) birthMonth = it.filter { c -> c.isDigit() } },
                                    label = { Text("MM") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = glassFieldColors()
                                )
                                OutlinedTextField(
                                    value = birthYear,
                                    onValueChange = { if (it.length <= 4) birthYear = it.filter { c -> c.isDigit() } },
                                    label = { Text("YYYY") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1.4f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = glassFieldColors()
                                )
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Language, null, tint = GoldyTokens.PrismEmerald, modifier = Modifier.size(18.dp))
                                Text("Preferred Language", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                quickLanguages.forEach { lang ->
                                    SelectPill(label = lang.nativeName, selected = preferredLocale == lang.code, onClick = { preferredLocale = lang.code })
                                }
                            }
                        }
                    }

                    1 -> {
                        Text("Your goal & daily rhythm", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                        Text("Goldy adjusts daily next steps to match who you want to become — and stays calm when days shift.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Text("What path or dream fits you best?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ConsumerHelpers.ROLE_AMBITIONS.forEach { role ->
                                    SelectPill(label = role, selected = roleAmbition == role, onClick = { roleAmbition = role })
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Text("Daily Schedule Style", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf("flexible" to "Changes Daily", "fixed" to "Fixed Hours", "shift" to "Shift / Late").forEach { (k, lbl) ->
                                    SelectPill(label = lbl, selected = scheduleStyle == k, onClick = { scheduleStyle = k }, modifier = Modifier.weight(1f))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(value = wakeTime, onValueChange = { wakeTime = it }, label = { Text("Wake Time") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = glassFieldColors())
                                OutlinedTextField(value = sleepTime, onValueChange = { sleepTime = it }, label = { Text("Sleep Time") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = glassFieldColors())
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AccessibilityNew, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                                Text("Hands-Free Preference", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ModeChoiceTile("Everyday Touch + Voice", "Best mix of quick buttons and voice replies", handsFreeMode == "everyday") { handsFreeMode = "everyday" }
                                ModeChoiceTile("Hands-Busy Mode", "Optimized for cooking, driving, gym & commuting", handsFreeMode == "hands_busy") { handsFreeMode = "hands_busy" }
                                ModeChoiceTile("Zero-Touch Accessibility", "Extra-clear voice-first help for elders, vision or tremor support", handsFreeMode == "zero_touch_accessibility") { handsFreeMode = "zero_touch_accessibility" }
                            }
                        }
                    }

                    2 -> {
                        Text("Almost ready!", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                        Text("Set gentle goals you can keep even on busy weeks, plus one family contact for hands-free calling.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.FitnessCenter, null, tint = GoldyTokens.PrismEmerald, modifier = Modifier.size(18.dp))
                                Text("Flexible Gym Goal", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Text("Miss a day? Totally fine — Goldy reshapes your week without resetting progress.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(3, 4, 5).forEach { d ->
                                    SelectPill(label = "$d days / wk", selected = gymDaysTarget == d, onClick = { gymDaysTarget = d }, modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Savings, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
                                Text("Monthly Savings Target", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(3000, 5000, 10000, 20000).forEach { amt ->
                                    SelectPill(label = "₹$amt", selected = savingsGoal == amt, onClick = { savingsGoal = amt })
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.FamilyRestroom, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                                Text("First Family Contact (Optional)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(value = famName, onValueChange = { famName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = glassFieldColors())
                                OutlinedTextField(value = famRelation, onValueChange = { famRelation = it }, label = { Text("Relation") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = glassFieldColors())
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = famPhone,
                                onValueChange = { famPhone = it },
                                label = { Text("Phone / WhatsApp Number") },
                                placeholder = { Text("+91 98xxxxxxxx") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = glassFieldColors()
                            )
                        }
                    }
                }

                if (validationError != null) {
                    Text(validationError!!, fontSize = 12.sp, color = GoldyTokens.AuraCoral)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1; validationError = null },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GoldyTokens.HairlineBright),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, null, tint = GoldyTokens.TextPrimary)
                        Text("Back", color = GoldyTokens.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }

                Button(
                    onClick = {
                        if (step == 0 && fullName.trim().length < 2) {
                            validationError = "Please enter your name so Goldy can greet you."
                            return@Button
                        }
                        if (step < 2) {
                            step += 1
                            validationError = null
                        } else {
                            val profile = initialProfile.copy(
                                fullName = fullName.trim(),
                                gender = gender,
                                birthDate = formattedBirthDate,
                                ageYears = computedAge,
                                preferredLocale = preferredLocale,
                                roleAmbition = roleAmbition,
                                scheduleStyle = scheduleStyle,
                                wakeTime = wakeTime.ifBlank { "07:00" },
                                sleepTime = sleepTime.ifBlank { "23:00" },
                                handsFreeMode = handsFreeMode,
                                monthlySavingsGoalInr = savingsGoal,
                                workoutDaysTarget = gymDaysTarget,
                                onboardingCompleted = true
                            )
                            val firstFam = if (famPhone.filter { it.isDigit() }.length >= 10) {
                                FamilyContact(
                                    id = "fm-onboard",
                                    name = famName.ifBlank { "Family" },
                                    relation = famRelation.ifBlank { "Loved One" },
                                    phone = famPhone.trim(),
                                    preferredLocale = preferredLocale,
                                    lastCalledNote = "Added today"
                                )
                            } else null
                            onComplete(profile, firstFam)
                        }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                ) {
                    Text(if (step < 2) "Next" else "Finish & Open Goldy", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (step < 2) Icon(Icons.Rounded.ChevronRight, null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun SelectPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) Color.White else Color(0x88141B2D),
        border = BorderStroke(1.dp, if (selected) Color.White else GoldyTokens.HairlineBorder)
    ) {
        Box(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) GoldyTokens.ObsidianBg else GoldyTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModeChoiceTile(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) GoldyTokens.AuraCyan.copy(alpha = 0.16f) else Color(0x55141B2D),
        border = BorderStroke(1.dp, if (selected) GoldyTokens.AuraCyan else GoldyTokens.HairlineBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                null,
                tint = if (selected) GoldyTokens.AuraCyan else GoldyTokens.TextSubtle,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = GoldyTokens.TextMuted)
            }
        }
    }
}
