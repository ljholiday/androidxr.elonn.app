package com.elonn.androidxr.core

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

private const val TAG = "ElonnNarrator"

/**
 * The on-device TTS engine is free to guess pronunciation on an invented word, and the English
 * voice reads "Elonn" as "Ellen". Respelling only the text sent to the engine -- never any
 * narration's own displayed/written text, which stays "Elonn" everywhere it's read on screen --
 * fixes the sound without changing what anyone reads. Locale-specific: "EE-lohn" by default,
 * "EH-lohn" for Latin American Spanish (no es-* narration exists yet, but the mapping is ready
 * for one).
 */
private val ELONN_WORD_REGEX = Regex("(?i)\\belonn\\b")

private fun respellForSpeech(text: String, language: String): String {
    val respelling = if (language.startsWith("es", ignoreCase = true)) "Eh-lohn" else "Ee-lohn"
    return ELONN_WORD_REGEX.replace(text, respelling)
}

/**
 * Wraps on-device android.speech.tts.TextToSpeech: narration is spoken on-device, not
 * pre-recorded audio; no media3/ExoPlayer anywhere in this app. A general Runtime primitive --
 * any Object's own content.narration gets spoken when it appears (ElonnApp's own narration
 * effect), not something keyed to any one Service.
 *
 * Whether the real XREAL Aura ships a working TTS engine at all is unverified. The Android TTS
 * API guarantees nothing about engine availability -- TextToSpeech.onInit reporting ERROR
 * (isReady staying false) is a real, expected possible outcome on this hardware, not a bug in
 * this class. Report back if it fails; do not add a speculative fallback (e.g. silent
 * captions-only) for an unconfirmed failure mode -- that is the user's call to make, not this
 * Runtime's to guess at.
 */
class Narrator(context: Context) {
    private var isReady = false

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        isReady = status == TextToSpeech.SUCCESS
        if (!isReady) {
            Log.e(TAG, "TextToSpeech.onInit reported failure (status=$status) -- no narration available on this device.")
        }
    }.also { engine ->
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {}

            @Deprecated("Deprecated in the platform API; onError(utteranceId, errorCode) below is the real handler.")
            override fun onError(utteranceId: String?) {
                onError(utteranceId, -1)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.e(TAG, "TTS utterance $utteranceId failed (errorCode=$errorCode).")
            }
        })
    }

    /** Speaks one piece of narration text. Whatever is showing it on screen advances or changes
     * independently of this -- nothing in this Runtime waits for speech to finish. */
    fun speak(text: String, language: String) {
        if (!isReady) return
        val locale = runCatching { Locale.forLanguageTag(language) }.getOrDefault(Locale.US)
        tts.setLanguage(locale)
        tts.speak(respellForSpeech(text, language), TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stop() {
        tts.stop()
    }

    fun shutdown() {
        tts.shutdown()
    }
}
