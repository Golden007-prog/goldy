package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import `in`.goldenskaraoke.sankalp.network.GoogleAssertion
import `in`.goldenskaraoke.sankalp.network.EmailSignIn
import `in`.goldenskaraoke.sankalp.platform.GoogleBrowser
import `in`.goldenskaraoke.sankalp.platform.GooglePkce
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun glassFieldColors() = goldyFieldColors()

/**
 * Gate 1: Clean consumer Google Sign-In backed by Supabase Auth.
 * Native Google sign-in first, with a separately verified email option.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleSignInScreen(
    bridge: PlatformBridge,
    repo: ConsumerRepository,
    onRequestNativeGoogleSignIn: (((GoogleAssertion?) -> Unit) -> Unit)?,
    onToggleTheme: () -> Unit,
    onCancelSwitch: (() -> Unit)? = null,
    reconnect: (() -> Unit)? = null,
    onSignedIn: (AuthSessionResult, UserOnboardingProfile?) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    var isBusy by remember { mutableStateOf(true) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var googleMessage by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<GoogleBrowser.Attempt?>(null) }
    fun current() = owner == bridge.getLocalPref("auth_user_id")

    LaunchedEffect(Unit) {
        // A browser can return after Android or iOS recreated the app.
        pending = GoogleBrowser.resume(owner)
        isBusy = pending != null
    }

    LaunchedEffect(pending) {
        val attempt = pending ?: return@LaunchedEffect
        val finished = withTimeoutOrNull(attempt.remainingMillis) {
            while (pending === attempt && current()) {
                val grant = GoogleBrowser.await(owner, attempt)
                if (pending !== attempt || !current()) return@withTimeoutOrNull false
                if (grant != null) {
                    val (result, profile) = repo.exchangeGoogle(grant)
                    if (pending !== attempt || !current()) return@withTimeoutOrNull false
                    if (result.ok && GoogleBrowser.complete(owner, attempt)) {
                        if (pending === attempt && current()) onSignedIn(result, profile)
                        return@withTimeoutOrNull true
                    }
                }
                // An older browser tab may return after a new attempt was started.
                // Keep waiting for the current link without replaying the previous code.
                googleMessage = "That sign-in didn’t finish. Return to the latest Google tab or cancel and try again."
            }
            false
        }
        if (finished == null && pending === attempt) {
            GoogleBrowser.cancel(owner, attempt)
            pending = null
            isBusy = false
            googleMessage = "Sign-in expired. Try Google again."
        }
    }

    fun startBrowser() {
        if (isBusy || showAccountSheet || !current()) return
        isBusy = true
        googleMessage = ""
        scope.launch {
            val attempt = GoogleBrowser.begin(owner)
            if (attempt == null || !current()) {
                isBusy = false
                googleMessage = "Couldn’t start Google sign-in. Unlock your device or use email."
                return@launch
            }
            pending = attempt
            bridge.openExternalUrl(GooglePkce.authorize(attempt.challenge))
        }
    }

    fun startGoogleSignIn() {
        if (isBusy || showAccountSheet || !current()) return
        if (onRequestNativeGoogleSignIn == null) {
            startBrowser()
            return
        }
        isBusy = true
        googleMessage = ""
        onRequestNativeGoogleSignIn { assertion ->
            scope.launch {
                if (!current()) return@launch
                if (assertion == null) {
                    googleMessage = "No account selected. Try again or use Google in your browser."
                } else {
                    val (result, profile) = repo.signInWithGoogleIdTokenV3(assertion)
                    if (!current()) return@launch
                    if (result.ok) {
                        onSignedIn(result, profile)
                        return@launch
                    }
                    googleMessage = "Couldn’t complete Google sign-in. Try Google in your browser."
                }
                isBusy = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalGoldyPalette.current.backdropBrush)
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onCancelSwitch != null && !isBusy) SelectPill("Cancel", false, onCancelSwitch)
                Spacer(Modifier.weight(1f))
                SelectPill(if (p.isLight) "Black mode" else "White mode", false, onToggleTheme)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GoldyLivingOrbHero(
                    ringXp = emptyMap(),
                    streakDays = 0,
                    isListening = false,
                    isLightMode = p.isLight,
                    onOrbTap = { if (!isBusy) startGoogleSignIn() },
                    centerHeadline = "Goldy",
                    centerSubtitle = "Your AI Companion"
                )

                Text(
                    text = "Everyday help, completely hands-free",
                    fontSize = 24.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Speak in your own language to read books, stay fit on flexible days, stop impulse spending, learn real skills, stay focused, and call family without touching your phone.",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = p.muted,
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
                if (reconnect != null && !isBusy && !showAccountSheet) {
                    Text("Couldn’t reconnect. Your saved items are still on this device.",
                        color = p.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    TextButton(onClick = reconnect) { Text("Try reconnecting", color = p.text) }
                }
                if (googleMessage.isNotBlank()) Text(googleMessage, fontSize = 13.sp, color = p.muted)
                Button(
                    onClick = { startGoogleSignIn() },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) {
                    if (isBusy) {
                        FourPetalThinkingSpinner(size = 22.dp, color = p.onInk)
                        Spacer(Modifier.width(10.dp))
                        Text("Signing in...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape).background(p.onInk),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("G", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("Continue with Google", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                val attempt = pending
                if (attempt != null) {
                    Text("Finish signing in with Google in your browser, then return to Goldy.",
                        fontSize = 14.sp, color = p.text, textAlign = TextAlign.Center)
                    TextButton(onClick = {
                        pending = null
                        scope.launch {
                            GoogleBrowser.cancel(owner, attempt)
                            isBusy = false
                            googleMessage = "Google sign-in cancelled."
                        }
                    }) { Text("Cancel sign-in", color = p.text) }
                } else if (onRequestNativeGoogleSignIn != null) {
                    TextButton(onClick = { startBrowser() }, enabled = !isBusy && !showAccountSheet) {
                        Text("Use Google in your browser", color = p.text)
                    }
                }

                OutlinedButton(
                    onClick = { showAccountSheet = true },
                    enabled = !isBusy && !showAccountSheet,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    border = BorderStroke(1.dp, p.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = p.surface, contentColor = p.text
                    )
                ) { Text("Continue with email", fontSize = 15.sp) }
            }
        }

        if (showAccountSheet) {
            EmailVerificationSheet(repo, onDismiss = { showAccountSheet = false }) { session, profile ->
                showAccountSheet = false
                onSignedIn(session, profile)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmailVerificationSheet(
    repo: ConsumerRepository,
    onDismiss: () -> Unit,
    onSignedIn: (AuthSessionResult, UserOnboardingProfile?) -> Unit
) {
    val p = LocalGoldyPalette.current
    // Dismissing the sheet cancels its requests and discards all entry state.
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var sentTo by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(seconds) {
        if (seconds > 0) {
            delay(1000)
            seconds--
        }
    }

    fun sendCode() {
        if (busy || seconds > 0) return
        val address = email.trim()
        if (!EmailSignIn.validEmail(address)) {
            error = "Enter a valid email address."
            return
        }
        code = ""
        error = null
        busy = true
        scope.launch {
            val message = repo.requestEmailCode(address)
            if (message == null) {
                sentTo = address
                seconds = 60
            } else error = message
            busy = false
        }
    }

    fun verify() {
        val address = sentTo ?: return
        if (busy || !EmailSignIn.validCode(code)) return
        val entered = code
        code = ""
        error = null
        busy = true
        scope.launch {
            val (session, profile) = repo.verifyEmailCode(address, entered)
            busy = false
            if (session.ok && session.userId.isNotBlank() && session.access_token.isNotBlank()) {
                onSignedIn(session, profile)
            } else error = session.error ?: "Couldn’t confirm this code. Please try again."
        }
    }

    ModalBottomSheet(
        onDismissRequest = { code = ""; onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = p.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val confirming = sentTo != null
            Text(if (confirming) "Check your email" else "Continue with email",
                fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            if (confirming) {
                Text("Enter the code sent to $sentTo. Keep it private and type it here yourself.",
                    fontSize = 15.sp, lineHeight = 22.sp, color = p.muted)
                OutlinedTextField(
                    value = code,
                    onValueChange = { input ->
                        if (input.length <= 10 && input.all { it in '0'..'9' }) {
                            code = input
                            error = null
                        }
                    },
                    enabled = !busy,
                    label = { Text("Verification code") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().semantics { password() },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = goldyFieldColors()
                )
            } else {
                Text("We’ll email a one-time code to sign you in or create an account.",
                    fontSize = 15.sp, lineHeight = 22.sp, color = p.muted)
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.take(254); error = null },
                    enabled = !busy,
                    label = { Text("Email address") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = goldyFieldColors()
                )
            }
            error?.let { Text(it, color = p.text, fontSize = 14.sp, lineHeight = 20.sp) }
            Button(
                onClick = { if (confirming) verify() else sendCode() },
                enabled = !busy && (!confirming || EmailSignIn.validCode(code)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
            ) {
                if (busy) FourPetalThinkingSpinner(size = 20.dp, color = p.muted)
                else Text(if (confirming) "Verify and continue" else "Send code", fontSize = 16.sp)
            }
            if (confirming) {
                TextButton(
                    onClick = { sendCode() }, enabled = !busy && seconds == 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(if (seconds > 0) "Resend in $seconds s" else "Resend code",
                        color = if (seconds > 0) p.muted else p.text)
                }
                TextButton(
                    onClick = { sentTo = null; code = ""; error = null; seconds = 0 },
                    enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Use another email", color = p.text) }
            }
        }
    }
}

@Composable
private fun TrustFeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val p = LocalGoldyPalette.current
    SmokedGlassCard(cornerRadius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(p.surfaceSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = p.ink, modifier = Modifier.size(18.dp))
            }
            Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = p.text, modifier = Modifier.weight(1f))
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
    onToggleTheme: () -> Unit,
    onCancelEdit: (() -> Unit)? = null,
    onPlanWithAi: (() -> Unit)? = null,
    onComplete: (UserOnboardingProfile, FamilyContact?) -> Unit
) {
    val p = LocalGoldyPalette.current
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember { mutableStateOf(initialProfile.fullName) }
    var gender by remember { mutableStateOf(initialProfile.gender.ifBlank { "Male" }) }
    val initParts = remember(initialProfile) {
        if (initialProfile.onboardingCompleted) initialProfile.birthDate.split("-") else emptyList()
    }
    var birthDay by remember { mutableStateOf(initParts.getOrNull(2).orEmpty()) }
    var birthMonth by remember { mutableStateOf(initParts.getOrNull(1).orEmpty()) }
    var birthYear by remember { mutableStateOf(initParts.getOrNull(0).orEmpty()) }
    var preferredLocale by remember { mutableStateOf(initialProfile.preferredLocale.ifBlank { "en-IN" }) }

    var roleAmbition by remember { mutableStateOf(initialProfile.roleAmbition.ifBlank { "AI & ML" }) }
    var scheduleStyle by remember { mutableStateOf(initialProfile.scheduleStyle.ifBlank { "flexible" }) }
    var wakeTime by remember { mutableStateOf(initialProfile.wakeTime.ifBlank { "07:00" }) }
    var sleepTime by remember { mutableStateOf(initialProfile.sleepTime.ifBlank { "23:00" }) }
    var handsFreeMode by remember { mutableStateOf(initialProfile.handsFreeMode.ifBlank { "everyday" }) }

    var gymDaysTarget by remember { mutableIntStateOf(initialProfile.workoutDaysTarget.coerceIn(3, 6)) }
    var savingsGoal by remember { mutableIntStateOf(initialProfile.monthlySavingsGoalInr) }
    var famName by remember { mutableStateOf("") }
    var famRelation by remember { mutableStateOf("") }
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
            .background(p.backdropBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onCancelEdit != null) SelectPill("Cancel", false, onCancelEdit)
                Spacer(Modifier.weight(1f))
                SelectPill(if (p.isLight) "Black mode" else "White mode", false, onToggleTheme)
            }
            Spacer(Modifier.height(16.dp))
            // Progress Bar
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("About You", "Your Routine", "Life Setup").forEachIndexed { idx, label ->
                    val active = idx <= step
                    val barColor by animateColorAsState(if (active) p.ink else p.border, tween(250), label = "bar")
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)).background(barColor))
                        Text(label, fontSize = 11.sp, fontWeight = if (idx == step) FontWeight.Bold else FontWeight.Medium, color = if (active) p.text else p.subtle, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier.weight(1f).verticalScroll(androidx.compose.runtime.key(step) { rememberScrollState() }).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    0 -> {
                        Text("Tell Goldy about you", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                        Text("This helps tailor your workouts, advice, language, and daily reminders.", fontSize = 13.sp, color = LocalGoldyPalette.current.muted)

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Person, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("Name & Gender", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                            Text("Gender", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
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
                                    Icon(Icons.Rounded.Cake, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                    Text("Birthday", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                                }
                                if (computedAge >= 0) GoldyGlassBadge("$computedAge yrs")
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
                                Icon(Icons.Rounded.Language, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("Preferred Language", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                        Text("Your goal & daily rhythm", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                        if (onPlanWithAi != null && !initialProfile.onboardingCompleted) {
                            SmokedGlassCard(cornerRadius = 22.dp) {
                                Text("Skip the forms", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.text)
                                Text("Finish setup with your details so far. Say one goal or choose an example, then review a week that fits.", color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                                Spacer(Modifier.height(12.dp))
                                SelectPill("Set up a goal with AI", true, {
                                    onComplete(initialProfile.copy(fullName = fullName.trim(), gender = gender,
                                        birthDate = formattedBirthDate, ageYears = computedAge,
                                        preferredLocale = preferredLocale, onboardingCompleted = true), null)
                                    onPlanWithAi()
                                }, Modifier.fillMaxWidth())
                            }
                            Text("Or choose your own schedule", fontSize = 16.sp, color = p.text)
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Text("What path or dream fits you best?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ConsumerHelpers.ROLE_AMBITIONS.forEach { role ->
                                    SelectPill(label = role, selected = roleAmbition == role, onClick = { roleAmbition = role })
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Text("Daily Schedule Style", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                                Icon(Icons.Rounded.AccessibilityNew, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("Hands-Free Preference", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                        Text("Almost ready!", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                        Text("Set gentle goals you can keep even on busy weeks, plus one family contact for hands-free calling.", fontSize = 13.sp, color = LocalGoldyPalette.current.muted)

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.FitnessCenter, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("Flexible Gym Goal", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                            }
                            Text("Miss a day? Totally fine — Goldy reshapes your week without resetting progress.", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(3, 4, 5).forEach { d ->
                                    SelectPill(label = "$d days / wk", selected = gymDaysTarget == d, onClick = { gymDaysTarget = d }, modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        SmokedGlassCard(cornerRadius = 22.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Savings, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("Monthly Savings Target", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                                Icon(Icons.Rounded.FamilyRestroom, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
                                Text("First Family Contact (Optional)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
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
                    Text(validationError!!, fontSize = 12.sp, color = LocalGoldyPalette.current.danger)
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
                        border = BorderStroke(1.dp, p.border),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, null, tint = p.text)
                        Text("Back", color = p.text, fontWeight = FontWeight.SemiBold)
                    }
                }

                Button(
                    onClick = {
                        if (step == 0 && fullName.trim().length < 2) {
                            validationError = "Please enter your name so Goldy can greet you."
                            return@Button
                        }
                        if (step == 0 && computedAge < 0) {
                            validationError = "Enter a valid birthday, including the four-digit year."
                            return@Button
                        }
                        if (step == 2 && famPhone.isNotBlank() && EmergencyCard.number(famPhone).isNullOrBlank()) {
                            validationError = "Enter a valid phone number or leave the contact blank."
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
                            val firstFam = if (famPhone.isNotBlank()) {
                                FamilyContact(
                                    id = "fm-onboard",
                                    name = famName.ifBlank { "Family" },
                                    relation = famRelation.ifBlank { "Loved One" },
                                    phone = EmergencyCard.number(famPhone).orEmpty(),
                                    preferredLocale = preferredLocale,
                                    lastCalledNote = "Added today"
                                )
                            } else null
                            onComplete(profile, firstFam)
                        }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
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
    val p = LocalGoldyPalette.current
    Surface(
        modifier = modifier.heightIn(min = 44.dp).goldyClick(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) p.ink else p.surfaceSubtle,
        border = BorderStroke(1.dp, if (selected) p.ink else p.border)
    ) {
        Box(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) p.onInk else p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModeChoiceTile(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) p.surfaceSubtle else p.surface,
        border = BorderStroke(1.dp, if (selected) p.ink else p.border)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                null,
                tint = if (selected) p.ink else p.subtle,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text(subtitle, fontSize = 11.sp, color = p.muted)
            }
        }
    }
}
