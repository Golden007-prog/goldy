package `in`.goldenskaraoke.sankalp

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/** A viewfinder and an idle analysis stream. Only an approved question activates the analyzer. */
internal class CameraSession(private val activity: ComponentActivity) {
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var view: PreviewView? = null

    fun start(target: PreviewView, streaming: (Boolean) -> Unit, fail: () -> Unit) {
        close()
        view = target
        target.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        target.scaleType = PreviewView.ScaleType.FIT_CENTER
        target.previewStreamState.observe(activity) { state ->
            if (target === view) streaming(state == PreviewView.StreamState.STREAMING)
        }
        target.doOnLayout {
            if (target !== view) return@doOnLayout
            val future = runCatching { ProcessCameraProvider.getInstance(activity) }.getOrElse {
                fail()
                return@doOnLayout
            }
            future.addListener({
                if (view !== target || activity.isFinishing || activity.isDestroyed) return@addListener
                runCatching {
                    val camera = future.get()
                    val rotation = target.display.rotation
                    val output = Preview.Builder().setTargetRotation(rotation).build()
                    output.setSurfaceProvider(target.surfaceProvider)
                    val stream = ImageAnalysis.Builder()
                        .setTargetRotation(rotation)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                        ).build())
                        .build()
                    // Keep the analyzed crop within the field of view shown to the user.
                    val group = UseCaseGroup.Builder().setViewPort(requireNotNull(target.viewPort))
                        .addUseCase(output).addUseCase(stream).build()
                    camera.bindToLifecycle(activity, CameraSelector.DEFAULT_BACK_CAMERA, group)
                    provider = camera
                    preview = output
                    analysis = stream
                }.onFailure { fail() }
            }, ContextCompat.getMainExecutor(activity))
        }
    }

    suspend fun nextFrame(owner: String, book: Boolean): ReviewedPage? {
        val stream = analysis ?: return null
        val claimed = AtomicBoolean(false)
        return try {
            withTimeoutOrNull(5_000) {
                suspendCancellableCoroutine<ReviewedPage?> { continuation ->
                    stream.setAnalyzer(Dispatchers.Default.asExecutor()) { image ->
                        try {
                            if (!continuation.isActive || !claimed.compareAndSet(false, true)) return@setAnalyzer
                            val frame = runCatching { prepare(image, owner, book) }.getOrNull()
                            // Cancellation can win after conversion but before the UI receives the frame.
                            continuation.resume(frame) { _, unused, _ ->
                                unused?.jpeg?.fill(0)
                                unused?.preview?.recycle()
                            }
                        } finally {
                            image.close()
                        }
                    }
                }
            }
        } finally {
            stream.clearAnalyzer()
        }
    }

    private fun prepare(image: ImageProxy, owner: String, book: Boolean): ReviewedPage? {
        val crop = image.cropRect
        if (crop.left < 0 || crop.top < 0 || crop.right > image.width || crop.bottom > image.height) return null
        val scale = CameraPolicy.scale(crop.width(), crop.height(), book) ?: return null
        if (CameraPolicy.scale(image.width, image.height, book) == null) return null
        val transform = Matrix().apply {
            setScale(scale, scale)
            postRotate(image.imageInfo.rotationDegrees.toFloat())
        }
        val source = image.toBitmap()
        val upright = Bitmap.createBitmap(source, crop.left, crop.top, crop.width(), crop.height(), transform, true)
        if (source !== upright) source.recycle()
        val bytes = ByteArrayOutputStream()
        for (quality in if (book) listOf(87, 76, 64) else listOf(78, 64)) {
            bytes.reset()
            if (!upright.compress(Bitmap.CompressFormat.JPEG, quality, bytes)) break
            if (bytes.size() in 1024..1_500_000) return ReviewedPage(bytes.toByteArray(), upright, owner)
        }
        upright.recycle()
        return null
    }

    fun close() {
        view?.previewStreamState?.removeObservers(activity)
        view = null
        analysis?.clearAnalyzer()
        val bound = listOfNotNull<UseCase>(preview, analysis)
        if (bound.isNotEmpty()) runCatching { provider?.unbind(*bound.toTypedArray()) }
        provider = null
        analysis = null
        preview = null
    }
}
