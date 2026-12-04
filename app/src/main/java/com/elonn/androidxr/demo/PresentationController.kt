package com.elonn.androidxr.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.elonn.androidxr.core.RuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Drives one presentation.sequence (decision.androidxr_presentation_sequence_architecture_
 * 20261203, agents.elonn.com #914) once its owning demo.presentation Object appears in an
 * ordinary RuntimeState. This replaces Demo.kt's DemoWalkthrough entirely -- not extended,
 * deleted -- and is never fetched by a call of its own: Demo is reached the same way any other
 * Service is, through the member's own request resolved by Conductor's ordinary Model-based
 * selection (demo.present is model_selectable), so a demo.presentation Object simply shows up in
 * a ServiceDataset like any other result. onNewState() below only starts INTERPRETING it once it
 * is already there -- this Runtime never invents the canonical fact that a demonstration is
 * wanted, only renders one once World says it exists.
 *
 * Every step is a bag of independent, optional presentation primitives -- advance()/
 * onInteraction()/onNarrationComplete()/onTimerElapsed() all read the CURRENT step's own
 * populated fields, never a hardcoded per-step/per-id case (the one narrow, acknowledged
 * exception is step.logo_move_reveal_entry's local UI reveal, which this build does not
 * implement at all: Entry is never hidden in the first place in this Runtime, so there is
 * nothing to reveal -- see demo.elonn.local's InvestorPitchSequence.php for the original intent).
 */
class PresentationController(
    private val scope: CoroutineScope,
    private val narrator: DemoNarrator,
    // The exact path MainActivity already dispatches every ordinary Action button through
    // (ElonnApp's own onDispatch) -- never a new call mechanism. Only ever invoked with a step's
    // own operation_invocation, which Demo authored and World delivered verbatim; this controller
    // never constructs one itself.
    private val dispatch: (label: String, operationInvocation: JSONObject) -> Unit,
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

    private fun enterStep(index: Int) {
        timerJob?.cancel()
        val seq = sequence
        val step = seq?.steps?.getOrNull(index)
        if (seq == null || step == null) {
            finish()
            return
        }
        currentStepIndex = index

        step.operationInvocation?.let { invocation -> dispatch(step.id, invocation) }
        step.narration?.let { narration -> narrator.speak(narration.text, narration.language) { onNarrationComplete() } }

        if (step.progression?.type == "elapsed_time") {
            val durationMs = (step.progression.durationMs ?: 0).toLong()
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
    fun onNarrationComplete() {
        if (currentStep?.progression?.type == "completion_event" && currentStep?.progression?.event == "narration") {
            advance()
        }
    }

    fun onTimerElapsed() {
        if (currentStep?.progression?.type == "elapsed_time") {
            advance()
        }
    }

    /**
     * A real gesture already flowing through SpatialCarryLayer's own movePolicy/resizePolicy/
     * onCollapsedChanged observers (MainActivity.kt) -- mirrors DemoWalkthrough's onDragged/
     * onResized/onCollapsed call sites exactly, generalized to read the current step's own
     * interaction data instead of a fixed step enum. type is "drag", "resize", or "collapse".
     */
    fun onInteraction(objectId: String, type: String) {
        val step = currentStep ?: return
        val progression = step.progression ?: return
        if (progression.type != "member_interaction") return
        val target = step.interaction?.target?.ref ?: return
        if (target != objectId) return
        val wantedType = step.interaction.type
        val matches = wantedType == type || (wantedType == "drag_or_resize" && (type == "drag" || type == "resize"))
        if (matches) advance()
    }

    private fun finish() {
        timerJob?.cancel()
        sequence = null
        currentStepIndex = -1
    }

    fun dispose() {
        timerJob?.cancel()
        narrator.stop()
    }
}
