package `in`.goldenskaraoke.sankalp

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** One synchronized CPU session. Only the serialized inference worker borrows this buffer. */
internal class SpeakerInput {
    private val buffer = ByteBuffer.allocateDirect(SpeakerGate.MAX_SAMPLES * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val zeros = FloatArray(2048)

    fun <T> useSamples(samples: FloatArray, block: (FloatBuffer) -> T): T {
        require(samples.size in 1..buffer.capacity())
        buffer.clear()
        try {
            buffer.put(samples)
            buffer.flip()
            return block(buffer)
        } finally {
            buffer.clear()
            var left = samples.size
            while (left > 0) {
                val n = minOf(left, zeros.size)
                buffer.put(zeros, 0, n)
                left -= n
            }
            buffer.clear()
        }
    }
}

internal object SpeakerEncoder {
    private const val MODEL = "speaker/redimnet2_b2.onnx"
    private var session: OrtSession? = null
    private val environment by lazy { OrtEnvironment.getEnvironment() }
    private val scratch by lazy { SpeakerInput() }
    @Volatile var activeThreads: Int = 0
        private set

    // Android packages the model as a compressed asset. Stream it into one
    // direct buffer rather than materializing two complete heap copies.
    private fun create(context: Context, options: OrtSession.SessionOptions): OrtSession {
        context.assets.open(MODEL, AssetManager.ACCESS_STREAMING).use { input ->
            val length = input.available()
            if (length in 1..64 * 1024 * 1024) {
                val data = ByteBuffer.allocateDirect(length)
                val block = ByteArray(64 * 1024)
                while (data.hasRemaining()) {
                    val n = input.read(block, 0, minOf(block.size, data.remaining()))
                    if (n <= 0) break
                    data.put(block, 0, n)
                }
                if (!data.hasRemaining() && input.read() == -1) {
                    data.flip()
                    return environment.createSession(data, options)
                }
            }
        }
        // Some asset providers report only an estimate in available().
        return context.assets.open(MODEL).use { environment.createSession(it.readBytes(), options) }
    }

    /** The synthetic instrumentation can choose the thread budget in a fresh process. */
    @Synchronized
    fun prepare(context: Context, threads: Int = 2): Boolean {
        if (session != null) return true
        if (threads !in 1..4) return false
        return runCatching {
            session = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(threads)
                options.setInterOpNumThreads(1)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                create(context, options)
            }
            activeThreads = threads
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun encode(context: Context, samples: FloatArray): FloatArray? = runCatching {
        if (samples.size !in 1..SpeakerGate.MAX_SAMPLES || Thread.currentThread().isInterrupted) return null
        if (session == null && !prepare(context)) return null
        val model = session ?: return null
        scratch.useSamples(samples) { floats ->
            OnnxTensor.createTensor(environment, floats, longArrayOf(1, samples.size.toLong())).use { input ->
                model.run(mapOf("waveform" to input)).use { result ->
                    ((result[0].value as? Array<*>)?.singleOrNull() as? FloatArray)?.takeIf { it.size == SpeakerGate.DIM }
                }
            }
        }
    }.getOrNull()
}
