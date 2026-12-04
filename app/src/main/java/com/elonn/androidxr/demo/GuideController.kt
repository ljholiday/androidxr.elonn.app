package com.elonn.androidxr.demo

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
 * decision.androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914) once its
 * owning demo.presentation Object appears in an ordinary RuntimeState. Demo is reached the same
 * way any other Service is, through the member's own request resolved by Conductor's ordinary
 * Model-based selection -- onNewState() below only starts INTERPRETING a sequence once it is
 * already there; this Runtime never invents the canonical fact that a demonstration is wanted.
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

    private var consumedObjectId: String? = null
    private var timerJob: Job? = null
    private var narrator: DemoNarrator? = null

    fun attachNarrator(narrator: DemoNarrator) {
        this.narrator = narrator
    }

    /** Called with every fresh RuntimeState (ElonnApp's own performCall result), same as any other Object/Finding observer. */
    fun onNewState(state: RuntimeState) {
        if (isActive) return // one sequence at a time; already running
        val candidate = state.objectsById.values.firstOrNull { it.type == "demo.presentation" } ?: return
        if (candidate.id == consumedObjectId) return // already played this exact Object once
        val parsed = parsePresentationSequence(candidate, state) ?: return
        consumedObjectId = candidate.id
        sequence = parsed
        enterStep(0)
    }

    /** Entry's search box was submitted -- fires regardless of what, if anything, comes back. */
    fun onSearchSubmitted() {
        matchMemberAction("search_submitted")
    }

    /**
     * A Finding, marker, or other result was opened. Classified generically from the opened
     * Object's own already-known fields -- never from a pre-known id -- never a hardcoded
     * per-Object branch:
     * - a geographic marker (has `location` -- the only Objects that render as Space markers at
     *   all, since nothing else is selectable in Full Space) is space_marker_selected;
     * - a conversation/thread Object is conversation_opened;
     * - anything else is an ordinary finding_opened.
     */
    fun onObjectOpened(obj: WorldObject) {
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

    private fun matchMemberAction(action: String) {
        val trigger = currentStep?.trigger ?: return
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
