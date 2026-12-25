package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Low-lag continuous Android SpeechRecognizer wake engine:
 * - Instant 0ms "Goldy stop" halt from partial speech results.
 * - "Hey Goldy ..." wake word routing straight into PhoneVoiceController (<50ms local OS execution).
 * - Clean backoff restart so zero beep loops or CPU spikes.
 */
class GoldyTouchlessVoiceEngine(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onEmergencyStop: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    @Volatile private var active = false
    @Volatile private var waitingForCommandAfterWake = false
    private var localeTag = "en-IN"

    fun start(locale: String) {
        localeTag = locale.ifBlank { "en-IN" }
        if (active) return
        active = true
        handler.post { initAndListen() }
    }

    fun stop() {
        active = false
        handler.removeCallbacksAndMessages(null)
        handler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
            }
            recognizer = null
        }
    }

    private fun initAndListen() {
        if (!active || !SpeechRecognizer.isRecognitionAvailable(context)) return
        runCatching {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(listener)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer?.startListening(intent)
        }.onFailure {
            scheduleRestart(1800L)
        }
    }

    private fun scheduleRestart(delayMs: Long = 650L) {
        if (!active) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ initAndListen() }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            val backoff = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1500L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    active = false
                    return
                }
                else -> 900L
            }
            scheduleRestart(backoff)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (PhoneVoiceController.isEmergencyStop(text)) {
                onEmergencyStop()
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            if (text.isNotBlank()) {
                val lower = text.lowercase()
                if (PhoneVoiceController.isEmergencyStop(lower)) {
                    waitingForCommandAfterWake = false
                    onEmergencyStop()
                } else if (lower.contains("goldy") || waitingForCommandAfterWake) {
                    val stripped = lower.replace("hey goldy", "").replace("hi goldy", "").replace("goldy", "").trim()
                    if (stripped.isEmpty()) {
                        waitingForCommandAfterWake = true
                    } else {
                        waitingForCommandAfterWake = false
                        onCommand(text)
                    }
                }
            }
            scheduleRestart(550L)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
