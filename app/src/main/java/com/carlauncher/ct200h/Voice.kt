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

/** Speaks over the music, turning it down while talking. Silent if the head unit has no speech engine. */
class Speaker(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var ready = false
    private var waiting: String? = null
    private var focus: AudioFocusRequest? = null
    private var retried = false
    @Volatile private var count = 0
    private var tts: TextToSpeech = connect()

    private fun connect(): TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        // Posted, because Android may call back before this constructor has returned.
        Handler(Looper.getMainLooper()).post {
            if (status == TextToSpeech.SUCCESS) { ready = true; waiting?.let { waiting = null; speak(it) } } else { waiting = null; speaking = false; Log.w("CTLauncher", "No speech engine") }
        }
    }

    fun say(text: String) { retried = false; speak(text) }

    /** Android drops the speech engine while the unit sleeps, so the first words after a start need a new connection. */
    private fun reconnect(text: String) {
        release()
        if (retried) return
        Log.i("CTLauncher", "Reconnecting speech"); retried = true; ready = false; waiting = text; speaking = true
        runCatching { tts.shutdown() }; tts = connect()
    }

    private fun speak(text: String) {
        if (!ready) { waiting = text; speaking = true; return }
        val me = "ct${++count}"; fun done(id: String?) { if (id == "ct$count") release() } // a message that was cut off must not end the one after it
        tts.setAudioAttributes(attrs)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { Log.i("CTLauncher", "Speaking") }
            override fun onDone(id: String?) = done(id)
            override fun onStop(id: String?, interrupted: Boolean) = done(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = done(id)
        })
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 26) focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build().also { audio.requestAudioFocus(it) }
        else audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        speaking = true
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, me) != TextToSpeech.SUCCESS) reconnect(text)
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
