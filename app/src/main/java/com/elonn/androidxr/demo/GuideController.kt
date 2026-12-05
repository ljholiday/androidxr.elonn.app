package com.elonn.androidxr.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.elonn.androidxr.core.RuntimeState
import com.elonn.androidxr.core.WorldObject
import org.json.JSONObject

/**
 * Drives one presentation.sequence (decision.androidxr_guided_walkthrough_20261204). Demo is
 * reached the same way any other Service is, through the member's own request resolved by
 * Conductor's ordinary Model-based selection -- this Runtime never invents the canonical fact
 * that a demonstration is wanted. A member searching for the demo is not consent to launch it:
 * the sequence starts only when the member actually opens the demo.presentation Finding, the
 * same ordinary open gesture as any other Object, handled in onObjectOpened() below.
 *
 * A beat never carries an operation_invocation and this controller never dispatches one of its
 * own. This controller never advances the sequence on its own: there is no observation of real
 * member interaction, no timer, and no narration-completion callback driving progression. The
 * only way any beat ever advances is onForwardPressed()/onBackPressed() below, called from the
 * explicit forward/back header every beat's own rendering shows
 * (DemoPresentationIntro/PresentationNarrationBanner). The member reads or hears a beat's
 * narration, does the real platform action it describes themselves, and presses forward
 * themselves when ready.
 */
class GuideController {
    var sequence: PresentationSequence? by mutableStateOf(null)
        private set
    var currentStepIndex: Int by mutableStateOf(-1)
        private set

    val currentStep: PresentationStep?
        get() = sequence?.steps?.getOrNull(currentStepIndex)

    val isActive: Boolean
        get() = currentStep != null

    /** The demo.presentation Object currently driving [sequence], if any -- the one Carry Object
     * whose own body renders this controller's welcome content directly (see MainActivity.kt's
     * CarryObjectBodyContent), never a second floating element elsewhere. */
    val activeObjectId: String?
        get() = consumedObjectId

    /** Non-null only while the sequence hasn't yet advanced past the LAST asset-targeting beat in
     * the whole sequence -- i.e. only during the welcome/intro phase, where Entry's own narration
     * banner (PresentationNarrationBanner) stays silent so the welcome content is never shown
     * twice. No beat after the welcome phase is ever itself asset-targeting, so this never
     * re-triggers once the welcome phase ends. */
    val activeAssetStep: PresentationStep?
        get() {
            val steps = sequence?.steps ?: return null
            val lastAssetIndex = steps.indexOfLast { it.target?.kind == "asset" }
            if (lastAssetIndex < 0 || currentStepIndex > lastAssetIndex) return null
            return steps.subList(0, currentStepIndex + 1).lastOrNull { it.target?.kind == "asset" }
        }

    private var consumedObjectId: String? = null
    private var lastState: RuntimeState? = null
    private var narrator: DemoNarrator? = null

    fun attachNarrator(narrator: DemoNarrator) {
        this.narrator = narrator
    }

    /** Called with every fresh RuntimeState (ElonnApp's own performCall result) -- only cached for
     * later lookup in onObjectOpened(); never starts anything on its own. */
    fun onNewState(state: RuntimeState) {
        lastState = state
    }

    /**
     * A Finding, marker, or other result was opened. Opening THE demo.presentation Object itself,
     * for the first time, is what starts the sequence (see class doc) -- parsed from whatever
     * RuntimeState onNewState() last cached, never a separate fetch of its own. Any other opened
     * Object is ordinary member activity this controller does not react to -- the member moves
     * the sequence forward themselves via onForwardPressed() below.
     */
    fun onObjectOpened(obj: WorldObject) {
        if (!isActive && obj.type == "demo.presentation" && obj.id != consumedObjectId) {
            val state = lastState ?: return
            val parsed = parsePresentationSequence(obj, state) ?: return
            consumedObjectId = obj.id
            sequence = parsed
            enterStep(0)
        }
    }

    /**
     * Explicit manual navigation (DemoPresentationIntro/PresentationNarrationBanner's own
     * forward/back header) -- the only way the sequence ever advances (see class doc).
     */
    fun onForwardPressed() {
        advance()
    }

    /** Re-enters the previous beat -- replays its narration exactly like first entering it,
     * since enterStep() is the single entry point for both directions. */
    fun onBackPressed() {
        if (currentStepIndex > 0) enterStep(currentStepIndex - 1)
    }

    private fun enterStep(index: Int) {
        val seq = sequence
        val step = seq?.steps?.getOrNull(index)
        if (seq == null || step == null) {
            finish()
            return
        }
        currentStepIndex = index

        step.narration?.let { narration -> narrator?.speak(narration.text, narration.language) }
    }

    private fun advance() {
        enterStep(currentStepIndex + 1)
    }

    /**
     * Explicit member-requested end (the nav header's own "End Demo" control) -- stops any
     * playing narration immediately and clears [consumedObjectId] too, not just what [finish]
     * resets, so reopening the Guided Walkthrough Finding afterward restarts the whole sequence
     * from its first beat instead of staying permanently consumed.
     */
    fun endDemo() {
        narrator?.stop()
        consumedObjectId = null
        finish()
    }

    private fun finish() {
        sequence = null
        currentStepIndex = -1
    }

    fun dispose() {
        narrator?.stop()
    }
}
