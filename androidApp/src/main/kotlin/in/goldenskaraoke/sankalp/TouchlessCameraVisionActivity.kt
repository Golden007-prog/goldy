package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldyDarkMonochromePalette
import `in`.goldenskaraoke.sankalp.ui.GoldyLightMonochromePalette
import `in`.goldenskaraoke.sankalp.ui.GoldyMonochromePalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/** Optional in-app viewfinder. There is no shutter, gallery access, file or continuous upload. */
class TouchlessCameraVisionActivity : ComponentActivity() {
    companion object {
        const val EXTRA_QUESTION = "spoken_question"
        const val EXTRA_LOCALE = "locale"
        const val BOOK_PAGE = "__BOOK_PAGE__"

        @Volatile private var visible: WeakReference<TouchlessCameraVisionActivity>? = null
        fun voicePreviewActive() = visible?.get()?.voiceSession == true

        fun askIfVisible(question: String): Boolean {
            val screen = visible?.get() ?: return false
            screen.runOnUiThread {
                if (visible?.get() === screen && !screen.isFinishing) screen.onQuestion(question)
            }
            return true
        }
    }

    private val bridge = PlatformBridge()
    private val camera = CameraSession(this)
    private var owner: String? = null
    private var reader: BookPageReader? = null
    private var job: Job? = null
    private var turn = 0L
    private var locale = "en-IN"
    private var question by mutableStateOf("What do you see?")
    private var message by mutableStateOf("")
    private var foreground by mutableStateOf(false)
    private var permitted by mutableStateOf(false)
    private var blocked by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var streaming by mutableStateOf(false)
    private var generation by mutableStateOf(0)
    private var busy by mutableStateOf(false)
    private var book by mutableStateOf(false)
    private var english by mutableStateOf(true)
    private var pageReviewed by mutableStateOf(false)
    private var voiceAllowed by mutableStateOf(false)
    @Volatile private var voiceSession = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted
        if (!granted) message = "Allow camera access to use live view."
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        AndroidAudioCoordinator.initContext(applicationContext)
        val original = intent.getStringExtra(EXTRA_QUESTION).orEmpty()
        locale = intent.getStringExtra(EXTRA_LOCALE).orEmpty().ifBlank { "en-IN" }
        owner = if (savedInstanceState == null) ReminderReceiver.currentOwner(this) else savedInstanceState.getString("owner")
        book = savedInstanceState?.getBoolean("book") ?: CameraPolicy.startsWithBook(original)
        english = savedInstanceState?.getBoolean("english") ?: locale.startsWith("en")
        when {
            !sameAccount() -> block("Sign in to use Goldy’s live view.")
            LiveViewPolicy.privateRequest(original) -> block("Keep private details out of view.")
            original.isNotBlank() && !CameraPolicy.startsWithBook(original) -> question = original.take(400)
        }
        val light = bridge.getLocalPref("ui_monochrome_light") == "true"
        val palette = if (light) GoldyLightMonochromePalette else GoldyDarkMonochromePalette
        window.statusBarColor = palette.bg.toArgb()
        window.navigationBarColor = palette.bg.toArgb()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        lifecycleScope.launch { VoiceLevel.stops.collect { closeLiveView() } }
        setContent {
            BackHandler { closeLiveView() }
            LiveView(palette)
        }
        if (!blocked && savedInstanceState == null && !hasCameraPermission()) {
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun sameAccount() = owner != null && owner == ReminderReceiver.currentOwner(this)
    private fun hasCameraPermission() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun block(reason: String) {
        blocked = true
        message = reason
    }

    private fun selectBook(selected: Boolean) {
        if (busy || book == selected) return
        bridge.stopAudio()
        book = selected
        message = ""
        resetConsent()
    }

    private fun resetConsent() {
        turn++
        voiceAllowed = false
        voiceSession = false
        GoldyTouchlessVoiceEngine.clearCameraFollowUp()
        pageReviewed = false
    }

    private fun onQuestion(spoken: String) {
        if (blocked || busy || spoken.isBlank()) return
        if (LiveViewPolicy.privateRequest(spoken)) {
            resetConsent()
            message = "Keep IDs and payment details private."
            return
        }
        if (CameraPolicy.startsWithBook(spoken)) selectBook(true)
        if (book) {
            pageReviewed = false
            message = "Review the page in live view before sharing."
            return
        }
        question = spoken.take(400)
        if (!voiceAllowed) {
            message = "Tap Explain once, or allow voice questions and ask again."
            return
        }
        ask(byVoice = true)
    }

    private fun ask(byVoice: Boolean) {
        if (!CameraPolicy.authorized(book, byVoice, voiceAllowed, pageReviewed,
                foreground && hasWindowFocus() && !blocked && !isFinishing, streaming, sameAccount(), busy)) return
        val account = owner ?: return
        val active = ++turn
        GoldyTouchlessVoiceEngine.clearCameraFollowUp()
        val request = BookPageReader()
        val isPage = book
        val useEnglish = english
        val prompt = question
        pageReviewed = false
        bridge.stopAudio()
        reader = request
        fun validView() = active == turn && foreground && hasWindowFocus() && streaming && !blocked &&
            !isFinishing && !isDestroyed && sameAccount() && hasCameraPermission() &&
            GoldyClonedCallAutopilot.activeSession() == null &&
            (!byVoice || (voiceSession && hasHandsFree()))
        busy = true
        message = if (isPage) "Reading the page…" else "Looking…"
        job = lifecycleScope.launch {
            try {
                val frame = camera.nextFrame(account, isPage)
                if (frame == null) {
                    message = "Couldn’t see clearly. Check the light and try again."
                    return@launch
                }
                val result = try {
                    if (!validView() || request !== reader) return@launch
                    withContext(Dispatchers.IO) {
                        request.read(applicationContext, frame, isPage, useEnglish, prompt, locale) {
                            validView() && request === reader && book == isPage
                        }
                    }
                } finally {
                    frame.jpeg.fill(0)
                    frame.preview.recycle()
                }
                if (!validView() || request !== reader) return@launch
                if (!sameAccount()) return@launch closeLiveView()
                message = if (result.partial) "Partial text\n" + result.text else result.text
                if (result.answered && !isPage) {
                    AndroidAudioCoordinator.playCameraAnswer(result.speech, result.text) {
                        lifecycleScope.launch {
                            if (validView() && voiceSession && hasHandsFree()) {
                                GoldyTouchlessVoiceEngine.armCameraFollowUp(applicationContext, account)
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Couldn’t read this view. Try again."
            } finally {
                if (request === reader) {
                    reader = null
                    busy = false
                }
            }
        }
    }

    private fun stopRequest() {
        reader?.cancel()
        reader = null
        job?.cancel()
        job = null
        if (busy) message = ""
        busy = false
        bridge.stopAudio()
    }

    private fun hasHandsFree() = SkydiveOverlayService.isRunning && bridge.isTouchlessAlwaysListening() &&
        VoiceIdentityVerifier.isReadyForHandsFree(this)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && foreground) {
            resetConsent()
            stopRequest()
        }
    }

    private fun closeLiveView() {
        if (visible?.get() === this) visible = null
        resetConsent()
        stopRequest()
        camera.close()
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Never persist a frame, access grant, voice permission, page confirmation or pending request.
        outState.putString("owner", owner)
        outState.putBoolean("book", book)
        outState.putBoolean("english", english)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (!blocked && !sameAccount()) return closeLiveView()
        SkydiveOverlayService.appForeground = true
        permitted = hasCameraPermission()
        foreground = true
        visible = WeakReference(this)
    }

    override fun onPause() {
        if (visible?.get() === this) visible = null
        foreground = false
        resetConsent()
        stopRequest()
        camera.close()
        streaming = false
        generation++
        SkydiveOverlayService.appForeground = false
        super.onPause()
    }

    private fun cameraFailed() {
        camera.close()
        resetConsent()
        streaming = false
        failed = true
        message = "Couldn’t start live view. Close other cameras and try again."
    }

    @Composable
    private fun LiveView(palette: GoldyMonochromePalette) {
        val primary = ButtonDefaults.buttonColors(
            containerColor = palette.ink, contentColor = palette.onInk,
            disabledContainerColor = palette.subtle, disabledContentColor = palette.muted
        )
        val showCamera = foreground && permitted && !blocked && !failed
        LaunchedEffect(showCamera, streaming, generation) {
            if (showCamera && !streaming) {
                delay(6500)
                if (!streaming && foreground && !isFinishing) cameraFailed()
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().background(palette.bg).statusBarsPadding().navigationBarsPadding().padding(16.dp)
        ) {
            val panelHeight = maxHeight * 0.45f
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Live view", color = palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = ::closeLiveView, modifier = Modifier.heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, palette.border)) {
                        Text(if (busy) "Stop" else "Close", color = if (busy) palette.danger else palette.text)
                    }
                }
                if (!showCamera) {
                    Text(message.ifBlank { "Allow camera access to use live view." }, color = palette.text, fontSize = 16.sp)
                    if (!blocked) Button(
                        onClick = {
                            if (!hasCameraPermission()) permission.launch(Manifest.permission.CAMERA)
                            else {
                                message = ""
                                generation++
                                permitted = true
                                failed = false
                            }
                        }, colors = primary, modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(if (failed) "Try again" else "Allow camera") }
                    return@Column
                }
                key(generation) {
                    AndroidView(
                        factory = { context ->
                            PreviewView(context).also { view ->
                                camera.start(view, { active ->
                                    streaming = active
                                    if (!active) {
                                        resetConsent()
                                        if (busy) stopRequest()
                                    }
                                }, ::cameraFailed)
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
                key(book, message) {
                    Column(
                        Modifier.heightIn(max = panelHeight).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (message.isNotBlank()) Text(message, color = palette.text, fontSize = 16.sp, lineHeight = 22.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (isBook in listOf(false, true)) {
                                Button(
                                    onClick = { selectBook(isBook) }, enabled = !busy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    border = BorderStroke(1.dp, if (book == isBook) palette.ink else palette.border),
                                    colors = if (book == isBook) primary else ButtonDefaults.buttonColors(
                                        containerColor = palette.surface, contentColor = palette.text,
                                        disabledContainerColor = palette.subtle, disabledContentColor = palette.muted
                                    )
                                ) { Text(if (isBook) "Book page" else "Product") }
                            }
                        }
                        if (!book) Text(question, color = palette.text, fontSize = 16.sp, lineHeight = 22.sp)
                        Text(
                            if (book) "Goldy sends one live frame to Sarvam. By default, Sarvam keeps the frame and results for 45 days."
                            else "Each question sends one live frame to Sarvam. Keep private details out of view. No picture is saved on your phone.",
                            color = palette.muted, fontSize = 14.sp, lineHeight = 20.sp
                        )
                        if (book) {
                            ReviewCheck("English text", english, !busy, palette) { english = it; pageReviewed = false }
                            ReviewCheck("I’ve reviewed this page. I can share it and it contains no private details.",
                                pageReviewed, streaming && !busy, palette) { pageReviewed = it }
                        } else {
                            if (hasHandsFree()) {
                                ReviewCheck("Allow spoken questions until I leave live view", voiceAllowed, streaming && !busy,
                                    palette) { allowed ->
                                    if (!allowed) resetConsent() else if (hasHandsFree()) {
                                        voiceAllowed = true
                                        voiceSession = true
                                    }
                                }
                            } else Text("For spoken questions, turn on hands-free listening in Voice first. You can use Explain once here.",
                                color = palette.muted, fontSize = 14.sp, lineHeight = 20.sp)
                        }
                    }
                }
                Button(
                    onClick = { ask(byVoice = false) },
                    enabled = streaming && !busy && (!book || pageReviewed),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = primary
                ) { Text(when {
                    !streaming -> "Starting camera…"
                    busy -> "Working…"
                    book -> "Read this page"
                    else -> "Explain once"
                }) }
            }
        }
    }
}

@Composable
private fun ReviewCheck(
    label: String, value: Boolean, enabled: Boolean, palette: GoldyMonochromePalette, change: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value, enabled = enabled, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(value, onCheckedChange = null, enabled = enabled, colors = CheckboxDefaults.colors(
            checkedColor = palette.ink, checkmarkColor = palette.onInk, uncheckedColor = palette.muted
        ))
        Text(label, Modifier.padding(start = 12.dp), color = palette.text, fontSize = 14.sp, lineHeight = 20.sp)
    }
}
