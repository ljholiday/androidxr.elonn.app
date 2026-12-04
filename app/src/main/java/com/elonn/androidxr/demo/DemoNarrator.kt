package com.elonn.androidxr.demo

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

private const val TAG = "ElonnDemoNarrator"

/**
 * Wraps on-device android.speech.tts.TextToSpeech (decision.androidxr_presentation_sequence_
 * architecture_20261203, agents.elonn.com #914 -- narration is spoken on-device, not pre-recorded
 * audio; no media3/ExoPlayer anywhere in this app, confirmed by grep before this was built).
 *
 * UNVERIFIED, blocking gate per the approved plan's verification step 4: whether the real XREAL
 * Aura ships a working TTS engine at all. The Android TTS API guarantees nothing about engine
 * availability -- TextToSpeech.onInit reporting ERROR (isReady staying false) is a real, expected
 * possible outcome on this hardware, not a bug in this class. Report back if it fails; do not add
 * a speculative fallback (e.g. silent captions-only) for an unconfirmed failure mode -- that is the
 * user's call to make, not this Runtime's to guess at.
 */
class DemoNarrator(context: Context) {
    private var isReady = false
    private var pendingOnDone: (() -> Unit)? = null

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        isReady = status == TextToSpeech.SUCCESS
        if (!isReady) {
            Log.e(TAG, "TextToSpeech.onInit reported failure (status=$status) -- no narration available on this device.")
        }
    }.also { engine ->
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                pendingOnDone?.invoke()
                pendingOnDone = null
            }

            @Deprecated("Deprecated in the platform API; onError(utteranceId, errorCode) below is the real handler.")
            override fun onError(utteranceId: String?) {
                onError(utteranceId, -1)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.e(TAG, "TTS utterance $utteranceId failed (errorCode=$errorCode).")
                // A step's own progression must still advance rather than stall the whole
                // sequence forever on a playback error -- the member already can't hear the
                // narration either way.
                pendingOnDone?.invoke()
                pendingOnDone = null
            }
        })
    }

    /**
     * Speaks one step's narration text. onDone fires exactly once, on TextToSpeech's own onDone
     * (or onError, so a playback failure never stalls PresentationController's progression) --
     * never a timer guess at how long speech will take. If the engine never initialized, onDone
     * fires immediately so the sequence's own progression still advances without audio.
     */
    fun speak(text: String, language: String, onDone: () -> Unit) {
        if (!isReady) {
            onDone()
            return
        }
        pendingOnDone = onDone
        val locale = runCatching { Locale.forLanguageTag(language) }.getOrDefault(Locale.US)
        tts.setLanguage(locale)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stop() {
        pendingOnDone = null
        tts.stop()
    }

    fun shutdown() {
        pendingOnDone = null
        tts.shutdown()
    }
}
