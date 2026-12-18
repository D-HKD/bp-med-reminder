package hk.danie.bpmed.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Best-effort spoken reminder. If the phone has no usable TTS engine this
 * quietly does nothing; the alarm sound and notification still work.
 */
class VoiceReminder(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {}
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var released = false
    private var pendingText: String? = null

    init {
        try {
            tts = TextToSpeech(context.applicationContext) init@{ status ->
                if (released) return@init
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    configure()
                    val text = pendingText
                    pendingText = null
                    if (text != null) speakNow(text)
                } else {
                    pendingText = null
                }
            }
        } catch (_: Exception) {
            tts = null
        }
    }

    fun speak(text: String) {
        if (released) return
        if (ready) {
            speakNow(text)
        } else {
            pendingText = text
        }
    }

    fun stop() {
        pendingText = null
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Best-effort.
        }
        onSpeakingChanged(false)
    }

    fun shutdown() {
        released = true
        pendingText = null
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Best-effort.
        }
        try {
            tts?.shutdown()
        } catch (_: Exception) {
            // Best-effort.
        }
        tts = null
        onSpeakingChanged(false)
    }

    private fun configure() {
        val engine = tts ?: return
        try {
            val locales = listOf(
                Locale.forLanguageTag("zh-HK"),
                Locale.TRADITIONAL_CHINESE,
                Locale.CHINESE,
                Locale.US
            )
            for (locale in locales) {
                val result = engine.setLanguage(locale)
                if (result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    break
                }
            }
            engine.setSpeechRate(0.9f)
            engine.setPitch(1.0f)
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onSpeakingChanged(true)
                }

                override fun onDone(utteranceId: String?) {
                    onSpeakingChanged(false)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onSpeakingChanged(false)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    onSpeakingChanged(false)
                }
            })
        } catch (_: Exception) {
            // Leave the alarm sound to do its job.
        }
    }

    private fun speakNow(text: String) {
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bpmed-alarm-voice")
        } catch (_: Exception) {
            // Best-effort.
        }
    }
}
