package `in`.goldenskaraoke.sankalp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.Dispatchers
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

/**
 * Goldy v4.0 Touchless Live CameraX Auto-Snap Vision.
 * Triggered by "Hey Goldy, open camera — what is this product and how to use it?"
 * Opens live rear viewfinder, auto-captures after 1.1s with ZERO shutter tap,
 * identifies the item + 3 "How to use it" steps in native language, and speaks aloud.
 */
class TouchlessCameraVisionActivity : ComponentActivity() {

    companion object {
        const val EXTRA_QUESTION = "spoken_question"
        const val EXTRA_LOCALE = "locale"
    }

    private var imageCapture: ImageCapture? = null
    private var statusText by mutableStateOf("Aim at any product — auto-scanning in 1s...")
    private var explanationText by mutableStateOf("")
    private var isScanning by mutableStateOf(false)
    private val bridge = PlatformBridge()
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidAudioCoordinator.initContext(applicationContext)
        val spokenQuestion = intent.getStringExtra(EXTRA_QUESTION).orEmpty()
            .ifBlank { "What is this product and how do I use it?" }
        val locale = intent.getStringExtra(EXTRA_LOCALE).orEmpty().ifBlank { "en-IN" }

        val autoScan = !intent.getStringExtra(EXTRA_QUESTION).isNullOrBlank()
        isScanning = autoScan
        if (!autoScan) statusText = "Frame a label. Tap Scan to send a photo for an explanation."
        val palette = if (bridge.getLocalPref("ui_monochrome_light") == "true")
            `in`.goldenskaraoke.sankalp.ui.GoldyLightMonochromePalette
        else `in`.goldenskaraoke.sankalp.ui.GoldyDarkMonochromePalette
        setContent {
            LaunchedEffect(Unit) {
                delay(1250L)
                if (isScanning && explanationText.isBlank()) {
                    captureAndExplain(spokenQuestion, locale)
                }
            }

            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF050505))) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).also { previewView ->
                            previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                if (isFinishing || isDestroyed) return@addListener
                                val provider = runCatching { providerFuture.get() }.getOrElse {
                                    isScanning = false
                                    statusText = "Couldn’t start the camera. Close and try again."
                                    return@addListener
                                }
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }
                                val cap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                imageCapture = cap
                                runCatching {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(
                                        this@TouchlessCameraVisionActivity,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        cap
                                    )
                                }.onFailure {
                                    imageCapture = null
                                    isScanning = false
                                    statusText = "Allow camera access, then reopen the camera."
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        }
                    }
                )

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
                        if (autoScan) "Goldy Camera · Auto-Scan" else "Goldy Camera",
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
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (explanationText.isBlank()) statusText else "What I see & how to use it",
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
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    isScanning = true
                                    explanationText = ""
                                    statusText = "Scanning again..."
                                    captureAndExplain(spokenQuestion, locale)
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(999.dp),
                                enabled = !isScanning,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.ink, contentColor = palette.onInk)
                            ) { Text(if (isScanning) "Scanning…" else if (explanationText.isEmpty()) "Scan" else "Scan again", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { bridge.stopAudio(); finish() },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, palette.danger)
                            ) { Text("Stop & Close", color = palette.danger, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
        }
    }

    private fun captureAndExplain(question: String, locale: String) {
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
                    val dataUri = imageProxyToBase64Jpeg(image)
                    image.close()
                    if (dataUri == null) {
                        statusText = "Could not capture frame. Tap Scan Again."
                        isScanning = false
                        return
                    }
                    lifecycleScope.launch {
                        val (text, wav) = withContext(Dispatchers.IO) {
                            callProductHowTo(dataUri, question, locale)
                        }
                        explanationText = text
                        isScanning = false
                        wav?.let { bridge.playBase64Wav(it) }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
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
        SkydiveOverlayService.instance?.pauseVoiceTemporarily(true)
    }

    override fun onPause() {
        SkydiveOverlayService.appForeground = false
        SkydiveOverlayService.instance?.pauseVoiceTemporarily(false)
        super.onPause()
    }

    override fun onDestroy() {
        bridge.stopAudio()
        super.onDestroy()
    }
}
