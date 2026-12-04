package com.elonn.androidxr.demo

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.elonn.androidxr.core.RuntimeState
import com.elonn.androidxr.core.WorldObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Drives one presentation.sequence (decision.androidxr_guided_walkthrough_20261204, supersedes
 * decision.androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914). Demo is
 * reached the same way any other Service is, through the member's own request resolved by
 * Conductor's ordinary Model-based selection -- this Runtime never invents the canonical fact
 * that a demonstration is wanted. The sequence does NOT start merely because its demo.presentation
 * Object appears as a search result (explicit correction this session: a member searching for the
 * demo is not consent to launch it) -- it starts only when the member actually opens that Finding,
 * the same ordinary open gesture as any other Object, handled in onObjectOpened() below.
 *
 * Unlike the superseded PresentationController, a beat never carries an operation_invocation and
 * this controller never dispatches one of its own: it only *observes* real member interaction
 * that was already going to happen anyway (a search, a Finding opened, a panel dragged, Full
 * Space entered, an RSVP sent) and advances when the CURRENT beat's own `trigger` matches the
 * generic kind of thing that just occurred -- never a specific Object id. World deliberately
 * never exposes a "what changed" diff (confirmed by reading Composer.php and its own regression
 * test), so every observation method below is called directly from the exact UI callback site
 * that already existed for its own, unrelated reason (MainActivity.kt) -- this controller adds
 * no new native event source.
 *
 * Every beat's own rendering (DemoPresentationIntro/PresentationNarrationBanner) also shows an
 * explicit forward/back header, calling onForwardPressed()/onBackPressed() below -- a universal
 * manual fallback, since not every beat's natural trigger has been confirmed to fire reliably on
 * real hardware (panel_rearranged's gesture-end detection, confirmed live this session, does
 * not). This never replaces a beat's own trigger; both paths call the same enterStep()/advance().
 */
class GuideController(
    private val scope: CoroutineScope,
) {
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
     * twice. A naive "most recent asset beat so far" (this property's previous, buggy form) never
     * resets once true, since no beat after the welcome phase is ever itself asset-targeting --
     * confirmed live this session: it stayed stuck through the entire rest of the sequence. */
    val activeAssetStep: PresentationStep?
        get() {
            val steps = sequence?.steps ?: return null
            val lastAssetIndex = steps.indexOfLast { it.target?.kind == "asset" }
            if (lastAssetIndex < 0 || currentStepIndex > lastAssetIndex) return null
            return steps.subList(0, currentStepIndex + 1).lastOrNull { it.target?.kind == "asset" }
        }

    private var consumedObjectId: String? = null
    private var lastState: RuntimeState? = null
    private var timerJob: Job? = null
    private var narrator: DemoNarrator? = null

    fun attachNarrator(narrator: DemoNarrator) {
        this.narrator = narrator
    }

    /** Called with every fresh RuntimeState (ElonnApp's own performCall result) -- only cached for
     * later lookup in onObjectOpened(); never starts anything on its own. */
    fun onNewState(state: RuntimeState) {
        lastState = state
    }

    /** Entry's search box was submitted -- fires regardless of what, if anything, comes back. */
    fun onSearchSubmitted() {
        matchMemberAction("search_submitted")
    }

    /**
     * A Finding, marker, or other result was opened. Opening THE demo.presentation Object itself,
     * for the first time, is what starts the sequence (see class doc) -- parsed from whatever
     * RuntimeState onNewState() last cached, never a separate fetch of its own. Any other opened
     * Object is classified generically from its own already-known fields -- never from a
     * pre-known id -- never a hardcoded per-Object branch:
     * - a geographic marker (has `location` -- the only Objects that render as Space markers at
     *   all, since nothing else is selectable in Full Space) is space_marker_selected;
     * - a conversation/thread Object is conversation_opened;
     * - anything else is an ordinary finding_opened.
     */
    fun onObjectOpened(obj: WorldObject) {
        if (!isActive && obj.type == "demo.presentation" && obj.id != consumedObjectId) {
            val state = lastState ?: return
            val parsed = parsePresentationSequence(obj, state) ?: return
            consumedObjectId = obj.id
            sequence = parsed
            enterStep(0)
            return
        }
        val action = when {
            obj.location != null -> "space_marker_selected"
            obj.type == "social.thread" || obj.type == "social.conversation" -> "conversation_opened"
            else -> "finding_opened"
        }
        matchMemberAction(action)
    }

    /**
     * A dispatched Action's own operation name -- the same real signal MainActivity.kt's
     * onDispatch already carries. Classified by operation name since this controller has no
     * other way to know an RSVP happened without duplicating Social's own operation naming
     * (social.elonn.local/src/Event.php is the ground truth for the real operation id).
     */
    fun onActionDispatched(operation: String) {
        if (operation.contains("rsvp", ignoreCase = true)) {
            matchMemberAction("event_rsvped")
        }
    }

    /**
     * Drag/resize/collapse-at-gesture-end on ANY currently open panel -- generalized from the
     * superseded controller's single-fixed-id gating. Which object moved is irrelevant to a
     * beat; only that the member rearranged something.
     */
    fun onPanelRearranged() {
        matchMemberAction("panel_rearranged")
    }

    fun onFullSpaceEntered() {
        matchMemberAction("full_space_entered")
    }

    fun onFullSpaceExited() {
        matchMemberAction("full_space_exited")
    }

    /**
     * Explicit manual navigation (DemoPresentationIntro/PresentationNarrationBanner's own
     * forward/back header) -- a general fallback for any beat whose natural trigger doesn't fire
     * on the real device. elapsed_time/narration_done/member_action triggers still fire normally
     * and still advance the sequence on their own; this is not a replacement for them, just a way
     * forward when one doesn't. Confirmed live this session that gesture-end detection for
     * panel_rearranged does not reliably fire on the real Aura hardware -- a universal control
     * covers that case and any future beat's trigger that turns out equally unreliable, without
     * content-coding each one specially.
     */
    fun onForwardPressed() {
        advance()
    }

    /** Re-enters the previous beat -- replays its narration and restarts its timer exactly like
     * first entering it, since enterStep() is the single entry point for both directions. */
    fun onBackPressed() {
        if (currentStepIndex > 0) enterStep(currentStepIndex - 1)
    }

    private fun matchMemberAction(action: String) {
        val trigger = currentStep?.trigger
        Log.d("ElonnGuideController", "matchMemberAction($action) currentStep=${currentStep?.id} trigger=$trigger")
        if (trigger == null) return
        if (trigger.type == "member_action" && trigger.action == action) {
            advance()
        }
    }

    private fun enterStep(index: Int) {
        timerJob?.cancel()
        val seq = sequence
        val step = seq?.steps?.getOrNull(index)
        if (seq == null || step == null) {
            finish()
            return
        }
        currentStepIndex = index

        step.narration?.let { narration -> narrator?.speak(narration.text, narration.language) { onNarrationComplete() } }

        if (step.trigger?.type == "elapsed_time") {
            val durationMs = (step.trigger.durationMs ?: 0).toLong()
            timerJob = scope.launch {
                delay(durationMs)
                onTimerElapsed()
            }
        }
    }

    private fun advance() {
        enterStep(currentStepIndex + 1)
    }

    /** DemoNarrator's onDone callback -- fires for both a completed utterance and a playback error, so narration is never a point where the sequence can silently stall. */
    private fun onNarrationComplete() {
        if (currentStep?.trigger?.type == "narration_done") {
            advance()
        }
    }

    private fun onTimerElapsed() {
        if (currentStep?.trigger?.type == "elapsed_time") {
            advance()
        }
    }

    private fun finish() {
        timerJob?.cancel()
        sequence = null
        currentStepIndex = -1
    }

    fun dispose() {
        timerJob?.cancel()
        narrator?.stop()
    }
}
