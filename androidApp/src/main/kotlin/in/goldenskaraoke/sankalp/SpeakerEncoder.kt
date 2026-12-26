package `in`.goldenskaraoke.sankalp

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.FloatBuffer

/** Process-scoped model. Raw microphone samples are used only for the duration of one inference. */
internal object SpeakerEncoder {
    private var session: OrtSession? = null

    @Synchronized
    fun encode(context: Context, samples: FloatArray): FloatArray? = runCatching {
        val env = OrtEnvironment.getEnvironment()
        val model = session ?: OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.addConfigEntry("session.intra_op.allow_spinning", "0")
            val bytes = context.assets.open("speaker/redimnet2_b2.onnx").use { it.readBytes() }
            env.createSession(bytes, options).also { session = it }
        }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(samples), longArrayOf(1, samples.size.toLong())).use { input ->
            model.run(mapOf("waveform" to input)).use { result ->
                ((result[0].value as? Array<*>)?.singleOrNull() as? FloatArray)?.copyOf()
            }
        }
    }.getOrNull()
}
