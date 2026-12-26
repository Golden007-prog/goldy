package `in`.goldenskaraoke.sankalp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.util.Base64
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Product questions can auto-scan. Book pages always require a separate, explicit review. */
class TouchlessCameraVisionActivity : ComponentActivity() {

    companion object {
        const val EXTRA_QUESTION = "spoken_question"
        const val EXTRA_LOCALE = "locale"
        const val BOOK_PAGE = "__BOOK_PAGE__"
    }

    private var imageCapture: ImageCapture? = null
    private var statusText by mutableStateOf("")
    private var explanationText by mutableStateOf("")
    private var isScanning by mutableStateOf(false)
    private var bookMode by mutableStateOf(false)
    private var pendingPage by mutableStateOf<ReviewedPage?>(null)
    private var pageReader: BookPageReader? = null
    private var pageJob: Job? = null
    private var ready by mutableStateOf(false)
    private var autoPending by mutableStateOf(false)
    private var retry by mutableStateOf(false)
    private var bindingAttempt by mutableStateOf(0)
    private var darkFrame by mutableStateOf(false)
    private var torch by mutableStateOf(false)
    private var camera: Camera? = null
    private var previewView: PreviewView? = null
    private var captureGeneration = 0
    private val bridge = PlatformBridge()
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidAudioCoordinator.initContext(applicationContext)
        lifecycleScope.launch {
            `in`.goldenskaraoke.sankalp.brain.VoiceLevel.stops.collect {
                autoPending = false
                discardPage()
                bridge.stopAudio()
                finish()
            }
        }
        val original = intent.getStringExtra(EXTRA_QUESTION).orEmpty()
        bookMode = original == BOOK_PAGE ||
            Regex("""(?i)\b(?:book|page|document|chapter|textbook|handwriting)\b""").containsMatchIn(original)
        val spokenQuestion = if (bookMode || original.isBlank()) "What is this product and how do I use it?" else original
        val locale = intent.getStringExtra(EXTRA_LOCALE).orEmpty().ifBlank { "en-IN" }

        val privateQuestion = CommandSafety.isSensitiveLabel(original) || CommandSafety.redactOtp(original).second ||
            Regex("""(?i)\b(?:a+dha+r|passport|identity|id|pan card|voter card|licen[cs]e|banking|statement|atm|ssn|invoice|receipt|cheque)\b""")
                .containsMatchIn(original)
        autoPending = savedInstanceState == null && !bookMode && original.isNotBlank() && !privateQuestion
        val palette = if (bridge.getLocalPref("ui_monochrome_light") == "true")
            `in`.goldenskaraoke.sankalp.ui.GoldyLightMonochromePalette
        else `in`.goldenskaraoke.sankalp.ui.GoldyDarkMonochromePalette
        setContent {
            BackHandler(enabled = pendingPage != null) { discardPage() }
            LaunchedEffect(bindingAttempt, ready, autoPending) {
                if (!ready) {
                    delay(5000)
                    if (!ready) retry = true
                    return@LaunchedEffect
                }
                delay(1250)
                // A streaming surface can precede the first exposed frame on slower cameras.
                for (attempt in 0..3) {
                    if (!ready || isFinishing || isDestroyed || isScanning || pendingPage != null || explanationText.isNotEmpty()) {
                        return@LaunchedEffect
                    }
                    darkFrame = previewIsDark()
                    if (!darkFrame || attempt == 3) break
                    delay(850)
                }
                if (autoPending && !bookMode && !privateQuestion && !darkFrame && !isScanning && pendingPage == null) {
                    autoPending = false
                    isScanning = true
                    captureAndExplain(spokenQuestion, locale)
                }
                if (darkFrame) autoPending = false
            }

            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF050505))) {
                key(bindingAttempt) {
                val attempt = bindingAttempt
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).also { previewView ->
                            this@TouchlessCameraVisionActivity.previewView = previewView
                            previewView.implementationMode = if (attempt % 2 == 0) PreviewView.ImplementationMode.COMPATIBLE
                                else PreviewView.ImplementationMode.PERFORMANCE
                            previewView.previewStreamState.observe(this@TouchlessCameraVisionActivity) { state ->
                                if (attempt == bindingAttempt) {
                                    ready = state == PreviewView.StreamState.STREAMING
                                    if (ready) retry = false
                                }
                            }
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                if (attempt != bindingAttempt || isFinishing || isDestroyed) return@addListener
                                val provider = runCatching { providerFuture.get() }.getOrElse {
                                    isScanning = false
                                    retry = true
                                    statusText = "Couldn’t start the camera. Close and try again."
                                    return@addListener
                                }
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }
                                val cap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                                        ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                                    ).build())
                                    .build()
                                imageCapture = cap
                                runCatching {
                                    provider.unbindAll()
                                    camera = provider.bindToLifecycle(
                                        this@TouchlessCameraVisionActivity,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        cap
                                    )
                                }.onFailure {
                                    imageCapture = null
                                    isScanning = false
                                    retry = true
                                    statusText = "Allow camera access, then reopen the camera."
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        }
                    }
                )
                }

                if (pendingPage == null) {
                // Precision Monochrome 4-Corner Auto-Snap Viewfinder Reticle
                Canvas(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 120.dp)
                        .size(230.dp)
                ) {
                    // Dual stroke keeps each corner visible on a bright or dark scene.
                    for (outline in listOf(true, false)) {
                    val c = if (outline) Color.Black.copy(alpha = 0.65f) else Color.White
                    val sw = if (outline) 4.dp.toPx() else 2.dp.toPx()
                    val l = 28.dp.toPx()
                    // Top-left
                    drawLine(c, Offset(0f, 0f), Offset(l, 0f), sw, StrokeCap.Round)
                    drawLine(c, Offset(0f, 0f), Offset(0f, l), sw, StrokeCap.Round)
                    // Top-right
                    drawLine(c, Offset(size.width, 0f), Offset(size.width - l, 0f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width, l), sw, StrokeCap.Round)
                    // Bottom-left
                    drawLine(c, Offset(0f, size.height), Offset(l, size.height), sw, StrokeCap.Round)
                    drawLine(c, Offset(0f, size.height), Offset(0f, size.height - l), sw, StrokeCap.Round)
                    // Bottom-right
                    drawLine(c, Offset(size.width, size.height), Offset(size.width - l, size.height), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - l), sw, StrokeCap.Round)
                    // Center crosshair
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawCircle(c.copy(alpha = 0.65f), if (outline) 5.dp.toPx() else 3.dp.toPx(), Offset(cx, cy))
                    }
                }

                // Minimal Monochrome Header
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 14.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(
                        when {
                            bookMode -> "Goldy Camera · Book page"
                            autoPending -> "Goldy Camera · Auto-scan"
                            else -> "Goldy Camera"
                        },
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                // Bottom Monochrome Explanation Sheet
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isScanning && !privateQuestion && explanationText.isBlank()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (book in listOf(false, true)) {
                                    val selected = book == bookMode
                                    Button(
                                        onClick = {
                                            autoPending = false
                                            bookMode = book
                                            statusText = ""
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        border = BorderStroke(1.dp, if (selected) palette.ink else palette.border),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (selected) palette.ink else palette.surface,
                                            contentColor = if (selected) palette.onInk else palette.text)
                                    ) { Text(if (book) "Book page" else "Product") }
                                }
                            }
                        }
                        Text(
                            when {
                                privateQuestion -> "Keep IDs and payment details private. Close the camera."
                                explanationText.isNotBlank() -> if (bookMode) statusText else "What I see & how to use it"
                                statusText.isNotBlank() -> statusText
                                retry -> "The camera hasn’t started. Check camera access or retry."
                                !ready -> "Starting camera…"
                                darkFrame -> "If the preview is dark, check the lens or turn on the light."
                                bookMode -> "Frame one printed book page. Review it before sharing."
                                autoPending -> "Hold steady. Goldy will send a product photo."
                                else -> "Frame a label. Scan sends a photo for an explanation."
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text
                        )
                        if (explanationText.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    explanationText,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.text
                                )
                            }
                        }
                        if ((darkFrame || torch) && ready && explanationText.isBlank() && !isScanning) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                                    OutlinedButton(onClick = {
                                        val light = !torch
                                        val future = camera?.cameraControl?.enableTorch(light)
                                        if (future != null) future.addListener({
                                            runCatching { future.get() }.onSuccess {
                                                torch = light
                                                darkFrame = false
                                            }.onFailure { statusText = "The light is unavailable." }
                                        }, ContextCompat.getMainExecutor(this@TouchlessCameraVisionActivity))
                                    }, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                        Text(if (torch) "Light off" else "Light on", color = palette.text)
                                    }
                                }
                                OutlinedButton(onClick = { restartCamera() }, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                    Text("Restart", color = palette.text)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    autoPending = false
                                    when {
                                        retry -> restartCamera()
                                        bookMode && explanationText.isNotBlank() -> discardPage()
                                        bookMode -> capturePage()
                                        else -> {
                                            isScanning = true
                                            explanationText = ""
                                            captureAndExplain(spokenQuestion, locale)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(999.dp),
                                enabled = !isScanning && !privateQuestion && (ready || retry),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.ink, contentColor = palette.onInk,
                                    disabledContainerColor = palette.subtle, disabledContentColor = palette.muted)
                            ) { Text(when {
                                retry -> "Retry"
                                isScanning -> "Scanning…"
                                bookMode -> if (explanationText.isBlank()) "Capture" else "New page"
                                explanationText.isBlank() -> "Scan"
                                else -> "Scan again"
                            }, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { bridge.stopAudio(); finish() },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, palette.danger)
                            ) { Text("Stop & Close", color = palette.danger, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                }
                pendingPage?.let { page ->
                    BookPageReview(page, palette, isScanning, locale.startsWith("en"), ::discardPage) { english ->
                        readPage(page, english)
                    }
                }
            }
        }
    }

    private fun previewIsDark(): Boolean {
        val preview = previewView ?: return true
        val bitmap = runCatching {
            val texture = preview.getChildAt(0) as? android.view.TextureView
            if (texture != null) texture.getBitmap(32, 32) else preview.bitmap
        }.getOrNull() ?: return true
        return try {
            var sum = 0
            for (x in 1..8) for (y in 1..8) {
                val pixel = bitmap.getPixel(bitmap.width * x / 9, bitmap.height * y / 9)
                sum += (54 * android.graphics.Color.red(pixel) + 183 * android.graphics.Color.green(pixel) +
                    19 * android.graphics.Color.blue(pixel)) / 256
            }
            sum / 64 < 18
        } finally {
            bitmap.recycle()
        }
    }

    private fun restartCamera() {
        previewView?.previewStreamState?.removeObservers(this)
        camera?.cameraControl?.enableTorch(false)
        ready = false
        retry = false
        torch = false
        darkFrame = false
        autoPending = false
        statusText = ""
        imageCapture = null
        bindingAttempt++
    }

    private fun discardPage() {
        captureGeneration++
        pageReader?.cancel()
        pageReader = null
        pageJob?.cancel()
        pageJob = null
        pendingPage = null
        explanationText = ""
        statusText = ""
        isScanning = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun readPage(page: ReviewedPage, english: Boolean) {
        if (page !== pendingPage || isScanning || !bookMode) return
        val reader = BookPageReader()
        pageReader = reader
        isScanning = true
        pageJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { reader.read(applicationContext, page, english) }
            if (page.owner != ReminderReceiver.currentOwner(applicationContext)) {
                discardPage()
                return@launch
            }
            if (reader !== pageReader || pendingPage !== page) return@launch
            pendingPage = null
            pageReader = null
            statusText = if (result.partial) "Book page · Partial text" else "Book page"
            explanationText = result.text
            isScanning = false
        }
    }

    private fun capturePage() {
        if (!ready || isScanning || !bookMode || pendingPage != null) return
        val owner = ReminderReceiver.currentOwner(this) ?: run {
            statusText = "Sign in before reading a book page."
            return
        }
        val cap = imageCapture ?: return
        val generation = ++captureGeneration
        isScanning = true
        statusText = "Preparing a private preview…"
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        cap.takePicture(ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rotation = image.imageInfo.rotationDegrees
                val bytes = try {
                    val src = image.planes[0].buffer
                    if (src.remaining() in 1..12_000_000) ByteArray(src.remaining()).also { src.get(it) } else null
                } finally {
                    image.close()
                }
                if (generation != captureGeneration || isFinishing || isDestroyed) return
                pageJob = lifecycleScope.launch {
                    val reviewed = withContext(Dispatchers.Default) {
                        bytes?.let { preparePage(it, rotation, owner) }
                    }
                    if (generation != captureGeneration) return@launch
                    if (owner != ReminderReceiver.currentOwner(applicationContext)) {
                        discardPage()
                        return@launch
                    }
                    isScanning = false
                    if (reviewed == null) {
                        statusText = "Couldn’t capture this page. Check the lighting and try again."
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        pendingPage = reviewed
                    }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                if (generation != captureGeneration) return
                discardPage()
                statusText = "Camera busy. Try again."
            }
        })
    }

    private fun preparePage(bytes: ByteArray, rotation: Int, owner: String): ReviewedPage? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val longEdge = maxOf(opts.outWidth, opts.outHeight)
        if (longEdge !in 200..16_000 || opts.outMimeType != "image/jpeg") return null
        opts.inJustDecodeBounds = false
        while (longEdge / opts.inSampleSize.coerceAtLeast(1) > 2400) {
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        }
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val scale = minOf(1f, 1800f / maxOf(source.width, source.height))
        val matrix = Matrix().apply { postRotate(rotation.toFloat()); postScale(scale, scale) }
        val straight = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (source !== straight) source.recycle()
        val out = ByteArrayOutputStream()
        val ok = straight.compress(Bitmap.CompressFormat.JPEG, 87, out)
        straight.recycle()
        if (!ok || out.size() !in 1024..1_500_000) return null
        val jpeg = out.toByteArray()
        val preview = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
        ReviewedPage(jpeg, preview, owner)
    }.getOrNull()

    private fun captureAndExplain(question: String, locale: String) {
        if (bookMode || pendingPage != null) return
        val generation = ++captureGeneration
        val cap = imageCapture ?: run {
            statusText = "Camera starting — tap Scan Again in a second."
            isScanning = false
            return
        }
        statusText = "Captured — reading product & instructions..."
        cap.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val dataUri = try {
                        if (generation != captureGeneration || isDestroyed || isFinishing || bookMode) return
                        imageProxyToBase64Jpeg(image)
                    } finally { image.close() }
                    if (dataUri == null) {
                        statusText = "Could not capture frame. Tap Scan Again."
                        isScanning = false
                        return
                    }
                    lifecycleScope.launch {
                        val (text, wav) = withContext(Dispatchers.IO) {
                            callProductHowTo(dataUri, question, locale)
                        }
                        if (generation != captureGeneration || isFinishing || bookMode) return@launch
                        explanationText = text
                        isScanning = false
                        wav?.let { bridge.playBase64Wav(it) }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (generation != captureGeneration) return
                    statusText = "Camera busy — tap Scan Again."
                    isScanning = false
                }
            }
        )
    }

    private fun imageProxyToBase64Jpeg(image: ImageProxy): String? = runCatching {
        val buf = image.planes[0].buffer
        val bytes = ByteArray(buf.remaining())
        buf.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rot = image.imageInfo.rotationDegrees.toFloat()
        val bmp = if (rot != 0f) {
            val m = Matrix().apply { postRotate(rot) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        } else raw
        val scaled = if (bmp.width > 960) {
            val nh = (bmp.height * (960f / bmp.width)).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bmp, 960, nh, true)
        } else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 74, out)
        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun callProductHowTo(dataUri: String, question: String, locale: String): Pair<String, String?> {
        return runCatching {
            val conn = (URL("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 35_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
            }
            val payload = buildJsonObject {
                put("action", "camera_product_howto")
                put("imageDataUri", dataUri)
                put("userQuestion", question)
                put("locale", locale)
            }.toString()
            conn.outputStream.use { it.write(payload.toByteArray()) }
            val resp = conn.inputStream.bufferedReader().readText()
            val obj = json.parseToJsonElement(resp).jsonObject
            val rawExp = obj["explanation"]?.jsonPrimitive?.content ?: "Could not identify the product clearly."
            val exp = cleanMarkdownForDisplay(rawExp)
            val wav = obj["audioBase64"]?.jsonPrimitive?.content
            exp to wav
        }.getOrElse {
            "Hold the product in clear light and tap Scan Again." to null
        }
    }

    private fun cleanMarkdownForDisplay(raw: String): String {
        return raw.lines().joinToString("\n") { line ->
            val stripped = line
                .replace("**", "")
                .replace("__", "")
                .replace(Regex("^#{1,6}\\s*"), "")
                .trimEnd()
            if (stripped.startsWith("* ")) "• " + stripped.removePrefix("* ")
            else if (stripped.startsWith("- ")) "• " + stripped.removePrefix("- ")
            else stripped
        }.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    override fun onResume() {
        super.onResume()
        SkydiveOverlayService.appForeground = true
        // A still-camera preview does not acquire audio. Leave the owner's Stop command available.
    }

    override fun onPause() {
        autoPending = false
        if (bookMode || isScanning) discardPage()
        if (torch) camera?.cameraControl?.enableTorch(false)
        torch = false
        SkydiveOverlayService.appForeground = false
        super.onPause()
    }

    override fun onDestroy() {
        bridge.stopAudio()
        super.onDestroy()
    }
}
