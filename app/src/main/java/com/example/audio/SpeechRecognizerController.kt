package com.example.audio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.model.AppLanguage
import java.util.Locale

private const val TAG = "SpeechRecognizerCtrl"

interface SpeechRecognizerCallbacks {
    fun onReady()
    fun onAmplitude(normalizedAmplitude: Float)
    fun onPartialTranscript(partialText: String)
    fun onFinalTranscript(transcript: String)
    fun onError(message: String)
}

/**
 * Activity-scoped [SpeechRecognizer] lifecycle manager.
 *
 * Ensures:
 * 1) [Manifest.permission.RECORD_AUDIO] and [SpeechRecognizer.isRecognitionAvailable] are verified
 *    before calling [SpeechRecognizer.createSpeechRecognizer].
 * 2) All recognizer operations execute on the main thread.
 * 3) Active sessions are cancelled in [onStop] and destroyed in [onDestroy].
 */
class SpeechRecognizerController(
    private val activity: ComponentActivity
) : DefaultLifecycleObserver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var activeCallbacks: SpeechRecognizerCallbacks? = null
    private var listening = false
    private var lastPartialText = ""

    val isListening: Boolean
        get() = listening

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun isAvailable(): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(activity) }.getOrDefault(false)

    fun startListening(
        language: AppLanguage,
        callbacks: SpeechRecognizerCallbacks
    ) {
        val preferredLocale = resolveSpeechLocale(language, resolveDeviceDefaultLocale())
        startListeningWithLocale(
            localeTag = preferredLocale,
            usedDeviceDefaultFallback = preferredLocale.equals(resolveDeviceDefaultLocale(), ignoreCase = true),
            callbacks = callbacks
        )
    }

    private fun startListeningWithLocale(
        localeTag: String,
        usedDeviceDefaultFallback: Boolean,
        callbacks: SpeechRecognizerCallbacks
    ) {
        runOnMainThread {
            if (activity.isFinishing || activity.isDestroyed) {
                callbacks.onError("Voice recognition cannot start while the screen is closing.")
                return@runOnMainThread
            }
            if (!hasAudioPermission()) {
                callbacks.onError("Microphone permission is required before starting voice recognition.")
                return@runOnMainThread
            }
            if (!isAvailable()) {
                callbacks.onError("Speech recognition service is not available on this device.")
                return@runOnMainThread
            }

            // Release any previous recognizer instance cleanly before creating a new one
            destroyRecognizerInternal()

            // Always bind to Android's device-default RecognitionService
            val recognizer = try {
                SpeechRecognizer.createSpeechRecognizer(activity)
            } catch (t: Throwable) {
                Log.e(TAG, "SpeechRecognizer.createSpeechRecognizer failed", t)
                callbacks.onError(
                    t.localizedMessage ?: "Could not initialize speech recognizer on this device."
                )
                return@runOnMainThread
            }

            activeCallbacks = callbacks
            lastPartialText = ""
            speechRecognizer = recognizer

            try {
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (activity.isFinishing || activity.isDestroyed) return
                        listening = true
                        activeCallbacks?.onReady()
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        if (!listening || activity.isFinishing || activity.isDestroyed) return
                        activeCallbacks?.onAmplitude(normalizeRmsDb(rmsdB))
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        listening = false
                    }

                    override fun onError(error: Int) {
                        listening = false
                        val cb = activeCallbacks
                        activeCallbacks = null
                        val partial = lastPartialText.trim()
                        lastPartialText = ""
                        if (activity.isFinishing || activity.isDestroyed || cb == null) return

                        if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                            partial.isNotEmpty()
                        ) {
                            cb.onFinalTranscript(partial)
                        } else if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                            partial.isNotEmpty()
                        ) {
                            cb.onFinalTranscript(partial)
                        } else if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                            !usedDeviceDefaultFallback
                        ) {
                            val deviceLocale = resolveDeviceDefaultLocale()
                            Log.w(TAG, "Locale $localeTag unsupported ($error); retrying with device default $deviceLocale")
                            startListeningWithLocale(
                                localeTag = deviceLocale,
                                usedDeviceDefaultFallback = true,
                                callbacks = cb
                            )
                        } else {
                            cb.onError(mapErrorMessage(error))
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
                        val cb = activeCallbacks
                        activeCallbacks = null
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val transcript = matches?.firstOrNull()?.trim().orEmpty()
                            .ifEmpty { lastPartialText.trim() }
                        lastPartialText = ""
                        if (activity.isFinishing || activity.isDestroyed || cb == null) return

                        if (transcript.isNotEmpty()) {
                            cb.onFinalTranscript(transcript)
                        } else {
                            cb.onError("No speech detected. Tap the mic and speak clearly.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (activity.isFinishing || activity.isDestroyed) return
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            lastPartialText = partial
                            activeCallbacks?.onPartialTranscript(partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                listening = true
                recognizer.startListening(intent)
                callbacks.onReady()
            } catch (t: Throwable) {
                Log.e(TAG, "SpeechRecognizer.startListening failed", t)
                listening = false
                activeCallbacks = null
                destroyRecognizerInternal()
                callbacks.onError(
                    t.localizedMessage ?: "Speech recognition could not start on this device."
                )
            }
        }
    }

    fun stopListening() {
        runOnMainThread {
            if (!listening) return@runOnMainThread
            listening = false
            runCatching { speechRecognizer?.stopListening() }
                .onFailure { Log.w(TAG, "stopListening warning: ${it.message}") }
        }
    }

    fun cancel() {
        runOnMainThread {
            listening = false
            activeCallbacks = null
            lastPartialText = ""
            runCatching { speechRecognizer?.cancel() }
                .onFailure { Log.w(TAG, "cancel warning: ${it.message}") }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        cancel()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        destroy()
    }

    fun destroy() {
        runOnMainThread {
            destroyRecognizerInternal()
        }
    }

    private fun destroyRecognizerInternal() {
        listening = false
        activeCallbacks = null
        lastPartialText = ""
        val current = speechRecognizer
        speechRecognizer = null
        if (current != null) {
            runCatching { current.cancel() }
                .onFailure { Log.w(TAG, "destroy cancel warning: ${it.message}") }
            runCatching { current.destroy() }
                .onFailure { Log.w(TAG, "destroy warning: ${it.message}") }
        }
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        internal fun resolveDeviceDefaultLocale(): String =
            Locale.getDefault().toLanguageTag().ifBlank { "en-US" }

        internal fun resolveSpeechLocale(
            language: AppLanguage,
            deviceDefaultTag: String = resolveDeviceDefaultLocale()
        ): String = language.speechLocale.ifBlank { deviceDefaultTag.ifBlank { "en-US" } }

        internal fun normalizeRmsDb(rmsdB: Float): Float {
            if (rmsdB.isNaN() || rmsdB.isInfinite()) return 0.1f
            // Typical Android SpeechRecognizer rmsdB range is roughly -2f..10f
            return ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
        }

        internal fun mapErrorMessage(errorCode: Int): String = when (errorCode) {
            SpeechRecognizer.ERROR_AUDIO ->
                "Microphone audio error. Check that no other app is using the mic."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission is required for voice input."
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Speech recognition network error. Use Whisper text below anytime."
            SpeechRecognizer.ERROR_NO_MATCH ->
                "Could not understand speech. Tap the mic and speak clearly."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "No speech heard. Tap the mic and speak right away."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "Voice recognizer is busy. Wait a moment and try again."
            SpeechRecognizer.ERROR_SERVER ->
                "Speech service is temporarily unavailable."
            SpeechRecognizer.ERROR_CLIENT ->
                "Voice input could not start. Tap Try Device Speech or check mic access."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "Selected speech language is unavailable on this phone. Check Google voice settings or type below."
            else ->
                "Voice recognition could not complete. Try again or type below."
        }
    }
}
