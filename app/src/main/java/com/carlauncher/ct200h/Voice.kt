package com.carlauncher.ct200h

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Head units route sound differently. If one way is silent in a car, another usually is not. */
enum class VoiceWay(val label: String, val usage: Int, val focus: Int) {
    GUIDANCE("Like navigation", AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK),
    PAUSE("Pause music", AudioAttributes.USAGE_MEDIA, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT),
    ALARM("Like an alarm", AudioAttributes.USAGE_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT),
}

/** Speaks over the music. Keeps trying for a while when the speech engine is still starting up with the car. */
class Speaker(private val context: Context, private val way: () -> VoiceWay) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var connecting = false
    private var waiting: String? = null
    private var waitingSince = 0L
    private var focus: AudioFocusRequest? = null
    private var retried = false
    @Volatile private var count = 0
    @Volatile private var started = 0 // the last message whose sound really began
    /** In words, for settings and the head unit report. */
    var status by mutableStateOf("Starting"); private set
    private var tts: TextToSpeech = connect()

    private fun connect(): TextToSpeech {
        connecting = true
        return TextToSpeech(context.applicationContext) { s -> main.post { connected(s == TextToSpeech.SUCCESS) } } // posted: Android may call back before the constructor has returned
    }

    private fun connected(ok: Boolean) {
        connecting = false
        if (ok) {
            ready = true
            status = when {
                runCatching { tts.setLanguage(Locale.getDefault()) }.getOrDefault(-2) >= 0 || runCatching { tts.setLanguage(Locale.US) }.getOrDefault(-2) >= 0 -> "Ready"
                else -> "Voice data missing"
            }
            waiting?.let { waiting = null; speak(it) }
        } else {
            status = "No speech app"; Log.w("CTLauncher", "No speech engine")
            // Just after a start the engine may not be running yet.
            if (waiting != null && SystemClock.elapsedRealtime() - waitingSince < 60_000) main.postDelayed({ if (!ready && !connecting) { runCatching { tts.shutdown() }; tts = connect() } }, 5000)
            else { waiting = null; release() }
        }
    }

    fun say(text: String) { retried = false; speak(text) }

    /** Android drops the speech engine while the unit sleeps, so the first words after a start need a new connection. */
    private fun reconnect(text: String) {
        release()
        if (retried) { status = "Speech app doesn't answer"; return }
        Log.i("CTLauncher", "Reconnecting speech"); retried = true; ready = false
        runCatching { tts.shutdown() }; wait(text); tts = connect()
    }

    private fun wait(text: String) { waiting = text; waitingSince = SystemClock.elapsedRealtime(); speaking = true }

    private fun speak(text: String) {
        if (!ready) { wait(text); if (!connecting) { runCatching { tts.shutdown() }; tts = connect() }; return }
        val n = ++count; val me = "ct$n"; fun done(id: String?) { if (id == "ct$count") main.post { if (id == "ct$count") release() } } // a message that was cut off must not end the one after it
        val w = way()
        val attrs = AudioAttributes.Builder().setUsage(w.usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val hadFocus = focus != null
        speaking = true
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 26) { val old = focus; focus = AudioFocusRequest.Builder(w.focus).setAudioAttributes(attrs).setOnAudioFocusChangeListener {}.build().also { audio.requestAudioFocus(it) }; old?.let { audio.abandonAudioFocusRequest(it) } }
        else audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, w.focus)
        // The unit needs a moment to switch from Bluetooth to Android's sound, or the first words are lost.
        main.postDelayed({
            if (n != count) return@postDelayed
            tts.setAudioAttributes(attrs)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { started = n; status = "Ready"; Log.i("CTLauncher", "Speaking") }
                override fun onDone(id: String?) = done(id)
                override fun onStop(id: String?, interrupted: Boolean) = done(id)
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (id == "ct$count") main.post { if (id == "ct$count") reconnect(text) } }
            })
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, me) != TextToSpeech.SUCCESS) reconnect(text)
            else main.postDelayed({ if (n == count && started != n && speaking) reconnect(text) }, 8000) // accepted, but no sound came
        }, if (hadFocus) 0 else 700)
    }

    private fun release() {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 26) focus?.let { audio.abandonAudioFocusRequest(it) } else audio.abandonAudioFocus(null)
        focus = null; speaking = false
    }

    /** True from the moment something is waiting to be said. */
    companion object { @Volatile var speaking = false; private set }
}

/** Listens for one spoken phrase using the device's speech service. */
class Listener(private val context: Context, private val onText: (String) -> Unit) {
    var active by mutableStateOf(false); private set
    var heard by mutableStateOf(""); private set
    var problem by mutableStateOf(""); private set
    private var recognizer: SpeechRecognizer? = null

    val busy get() = active && problem.isEmpty()
    val available get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() {
        cancel(); heard = ""; problem = ""; active = true
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (t.isBlank()) problem = "I didn't catch that" else { cancel(); onText(t) }
                }
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it } }
                override fun onError(e: Int) {
                    Log.i("CTLauncher", "Speech error $e")
                    problem = when (e) {
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice search needs internet"
                        SpeechRecognizer.ERROR_AUDIO -> "The microphone isn't available"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "The speech service needs microphone access"
                        else -> "I didn't catch that"
                    }
                }
                override fun onReadyForSpeech(p: Bundle?) { Log.i("CTLauncher", "Listening") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        }
    }

    fun cancel() { recognizer?.destroy(); recognizer = null; active = false }
}

/** "Navigate to the airport, please" becomes "the airport". */
fun destinationIn(spoken: String): String {
    var s = spoken.trim().trimEnd('.', '?', '!')
    s = s.replace(Regex("^(ok |okay |hey |please |can you |could you )+", RegexOption.IGNORE_CASE), "")
    s = s.replace(Regex("^(set (my |the )?(gps|destination|location|navigation) to|(navigate|directions|drive|route|go|get|take me|bring me)( me)? to|take me|navigate|go|find|search for)\\s+", RegexOption.IGNORE_CASE), "")
    return s.replace(Regex("[, ]+please$", RegexOption.IGNORE_CASE), "").trim()
}
