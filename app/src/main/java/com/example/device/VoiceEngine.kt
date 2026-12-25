package com.example.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.VoicePersona
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val VOICE_TAG = "VoiceEngine"

class VoiceEngine(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    private var currentPersona: VoicePersona = VoicePersona.WARM
    private var currentSpeechRate: Float = 1.0f
    private var handsFreeDesired = false
    private var isForegroundActive = true
    private var released = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceStatus = MutableStateFlow("Preparing voice…")
    val voiceStatus: StateFlow<String> = _voiceStatus.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    private var restartRunnable: Runnable? = null

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "Failed to create TextToSpeech", e)
            _voiceStatus.value = "Voice unavailable on this device"
        }
    }

    override fun onInit(status: Int) {
        if (released) return
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.language = Locale.US
            pickNaturalVoice()
            applyVoiceTuning()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post {
                        _isSpeaking.value = true
                        _rmsLevel.value = 0.65f
                        stopListeningInternal()
                    }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        _isSpeaking.value = false
                        _rmsLevel.value = 0f
                        if (handsFreeDesired && isForegroundActive) {
                            scheduleListeningRestart(450L)
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        _isSpeaking.value = false
                        _rmsLevel.value = 0f
                        if (handsFreeDesired && isForegroundActive) {
                            scheduleListeningRestart(650L)
                        }
                    }
                }
            })
            _voiceStatus.value = "Natural voice ready"
        } else {
            _voiceStatus.value = "Text-to-speech unavailable"
        }
    }

    private fun pickNaturalVoice() {
        val voices = try { tts?.voices.orEmpty() } catch (_: Exception) { emptySet() }
        val englishVoices = voices.filter { it.locale.language.equals("en", ignoreCase = true) }
        val bestVoice = englishVoices
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenByDescending { it.locale.country.equals("US", ignoreCase = true) }
                    .thenBy { if (it.isNetworkConnectionRequired) 0 else 1 }
            )
            .firstOrNull()
        if (bestVoice != null) {
            try {
                tts?.voice = bestVoice
                Log.d(VOICE_TAG, "Selected natural voice: ${bestVoice.name} (quality=${bestVoice.quality})")
            } catch (e: Exception) {
                Log.w(VOICE_TAG, "Could not apply selected voice", e)
            }
        }
    }

    fun updateTuning(persona: VoicePersona, speechRate: Double) {
        currentPersona = persona
        currentSpeechRate = speechRate.toFloat().coerceIn(0.6f, 1.6f)
        applyVoiceTuning()
    }

    private fun applyVoiceTuning() {
        if (!ttsReady) return
        val pitch = currentPersona.pitch
        val rate = (currentSpeechRate * currentPersona.rateMultiplier).coerceIn(0.65f, 1.55f)
        tts?.setPitch(pitch)
        tts?.setSpeechRate(rate)
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun setHandsFreeEnabled(enabled: Boolean) {
        handsFreeDesired = enabled
        if (enabled && isForegroundActive) {
            if (!hasMicPermission()) {
                _voiceError.value = "Microphone permission is needed for hands-free listening."
                return
            }
            if (!_isSpeaking.value) {
                startListeningOnce()
            }
        } else {
            cancelScheduledRestart()
            stopListeningInternal()
        }
    }

    fun setForegroundActive(active: Boolean) {
        isForegroundActive = active
        if (!active) {
            cancelScheduledRestart()
            stopListeningInternal()
        } else if (handsFreeDesired && !_isSpeaking.value && hasMicPermission()) {
            scheduleListeningRestart(400L)
        }
    }

    fun speak(text: String, flush: Boolean = true) {
        val clean = text.trim()
        if (clean.isEmpty() || released) return
        if (!ttsReady) {
            Log.w(VOICE_TAG, "TTS not ready yet; skipping utterance")
            return
        }
        mainHandler.post {
            stopListeningInternal()
            cancelScheduledRestart()
            applyVoiceTuning()
            val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            tts?.speak(clean, queueMode, params, "pf_${UUID.randomUUID()}")
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            tts?.stop()
            _isSpeaking.value = false
            _rmsLevel.value = 0f
            if (handsFreeDesired && isForegroundActive) {
                scheduleListeningRestart(400L)
            }
        }
    }

    fun triggerSingleListen() {
        if (!hasMicPermission()) {
            _voiceError.value = "Allow microphone access to speak to PulseFlow."
            return
        }
        if (_isSpeaking.value) {
            stopSpeaking()
        }
        startListeningOnce()
    }

    fun clearError() {
        _voiceError.value = null
    }

    private fun startListeningOnce() {
        mainHandler.post {
            if (released || !isForegroundActive || _isSpeaking.value) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _voiceError.value = "Speech recognition is unavailable on this device."
                return@post
            }
            try {
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                        setRecognitionListener(createListener())
                    }
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                _partialTranscript.value = ""
                _voiceError.value = null
                _isListening.value = true
                recognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(VOICE_TAG, "Failed to start SpeechRecognizer", e)
                _isListening.value = false
                _voiceError.value = "Could not start listening right now."
            }
        }
    }

    private fun stopListeningInternal() {
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        _isListening.value = false
        _rmsLevel.value = if (_isSpeaking.value) 0.65f else 0f
    }

    private fun cancelScheduledRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun scheduleListeningRestart(delayMs: Long) {
        cancelScheduledRestart()
        val r = Runnable {
            if (!released && handsFreeDesired && isForegroundActive && !_isSpeaking.value && hasMicPermission()) {
                startListeningOnce()
            }
        }
        restartRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!_isSpeaking.value) {
                _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _isListening.value = false
            _rmsLevel.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _rmsLevel.value = 0f
            val delay = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 700L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1500L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    _voiceError.value = "Microphone permission is required."
                    return
                }
                else -> 1200L
            }
            if (handsFreeDesired && isForegroundActive && !_isSpeaking.value) {
                scheduleListeningRestart(delay)
            }
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _rmsLevel.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _partialTranscript.value = ""
            if (best.isNotEmpty()) {
                _finalTranscripts.tryEmit(best)
            } else if (handsFreeDesired && isForegroundActive && !_isSpeaking.value) {
                scheduleListeningRestart(600L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _partialTranscript.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun release() {
        released = true
        cancelScheduledRestart()
        mainHandler.post {
            try {
                recognizer?.destroy()
                recognizer = null
            } catch (_: Exception) {
            }
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
        }
    }
}
