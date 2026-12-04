package com.elonn.androidxr.demo

import com.elonn.androidxr.core.RuntimeState
import com.elonn.androidxr.core.WorldObject
import org.json.JSONObject

/**
 * Mirrors demo.elonn.local's presentation.sequence Resource exactly (decision.
 * androidxr_guided_walkthrough_20261204, supersedes decision.
 * androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914;
 * demo.elonn.local's GuidedWalkthrough.php is the ground truth for this shape). Every beat is
 * an independent bag of optional presentation primitives, not a cue-type enum keyed to one script
 * -- GuideController reads each beat's own populated fields, never a hardcoded per-beat case.
 *
 * A beat never names a pre-known Object id and never carries an operation_invocation: it only
 * reacts, via `trigger.action`, to the generic *kind* of thing the member just did -- the real
 * Finding/panel/conversation/event a beat reacts to always comes from the member's own ordinary
 * request, resolved by Conductor like any other Call.
 */
data class StepTarget(val kind: String, val ref: String)

data class ReferenceFrame(val type: String, val relativeTo: String?)

/** Already in the unit demo.elonn.local declares (meters); converted to Compose Dp only at the render site (PresentationRendering.kt), never here. */
data class StepPosition(val unit: String, val x: Double, val y: Double, val z: Double)

data class StepAnimation(val effect: String, val durationMs: Int, val easing: String)

/**
 * type is one of elapsed_time | narration_done | member_action | continue_button (demo.
 * elonn.local's presentation.sequence Resource doc). `action` is populated only for
 * member_action, and is a generic action name (search_submitted, finding_opened,
 * panel_rearranged, full_space_entered, full_space_exited, space_marker_selected,
 * conversation_opened, event_rsvped) -- never an Object id or ref. continue_button carries no
 * action: it is an explicit member-pressed control (GuideController.onContinuePressed()), used
 * only where the natural interaction a beat would otherwise key off can't be reliably detected.
 */
data class StepTrigger(val type: String, val durationMs: Int?, val action: String?)

data class StepNarration(val text: String, val language: String)

data class StepSuggestedPrompt(val text: String)

data class PresentationStep(
    val id: String,
    val target: StepTarget?,
    val frame: ReferenceFrame?,
    val position: StepPosition?,
    val animation: StepAnimation?,
    val trigger: StepTrigger?,
    val narration: StepNarration?,
    val suggestedPrompt: StepSuggestedPrompt?,
)

data class PresentationSequence(
    val objectId: String,
    val resourceId: String,
    val requiredCapabilities: List<String>,
    val steps: List<PresentationStep>,
)

/**
 * Builds a PresentationSequence from a demo.presentation Object already present in an ordinary
 * RuntimeState -- never fetched by a dedicated call (see GuideController's own doc for why).
 * Returns null when the Object's declared Resource is missing or isn't a presentation.sequence --
 * a malformed Dataset is not something this Runtime tries to partially render.
 */
fun parsePresentationSequence(obj: WorldObject, state: RuntimeState): PresentationSequence? {
    val resourceId = obj.content.optString("sequence_resource").takeIf { it.isNotBlank() } ?: return null
    val resource = state.resourcesById[resourceId] ?: return null
    // Resource.type (canonical/resource.md's {id, type, content}) lands in WorldResource.kind --
    // readResources()'s own fallback chain (content.kind, else payload.type) -- since Demo's
    // presentation.sequence Resource never sets a content.kind of its own.
    if (resource.kind != "presentation.sequence") return null
    val content = resource.content

    val requiredCapabilities = (0 until (content.optJSONArray("required_capabilities")?.length() ?: 0))
        .mapNotNull { content.optJSONArray("required_capabilities")?.optString(it) }

    val stepsArray = content.optJSONArray("steps") ?: return null
    val steps = (0 until stepsArray.length()).mapNotNull { index ->
        stepsArray.optJSONObject(index)?.let(::parseStep)
    }
    if (steps.isEmpty()) return null

    return PresentationSequence(
        objectId = obj.id,
        resourceId = resourceId,
        requiredCapabilities = requiredCapabilities,
        steps = steps,
    )
}

private fun parseStep(payload: JSONObject): PresentationStep? {
    val id = payload.optString("id").takeIf { it.isNotBlank() } ?: return null
    return PresentationStep(
        id = id,
        target = parseTarget(payload.optJSONObject("target")),
        frame = parseFrame(payload.optJSONObject("frame")),
        position = parsePosition(payload.optJSONObject("position")),
        animation = parseAnimation(payload.optJSONObject("animation")),
        trigger = parseTrigger(payload.optJSONObject("trigger")),
        narration = parseNarration(payload.optJSONObject("narration")),
        suggestedPrompt = parseSuggestedPrompt(payload.optJSONObject("suggested_prompt")),
    )
}

private fun parseTarget(target: JSONObject?): StepTarget? {
    if (target == null) return null
    val kind = target.optString("kind").takeIf { it.isNotBlank() } ?: return null
    val ref = target.optString("ref").takeIf { it.isNotBlank() } ?: return null
    return StepTarget(kind, ref)
}

private fun parseFrame(frame: JSONObject?): ReferenceFrame? {
    if (frame == null) return null
    val type = frame.optString("type").takeIf { it.isNotBlank() } ?: return null
    return ReferenceFrame(type, frame.optString("relative_to").takeIf { it.isNotBlank() })
}

private fun parsePosition(position: JSONObject?): StepPosition? {
    if (position == null) return null
    if (!position.has("x") || !position.has("y") || !position.has("z")) return null
    return StepPosition(
        unit = position.optString("unit").ifBlank { "meters" },
        x = position.optDouble("x"),
        y = position.optDouble("y"),
        z = position.optDouble("z"),
    )
}

private fun parseAnimation(animation: JSONObject?): StepAnimation? {
    if (animation == null) return null
    val effect = animation.optString("effect").takeIf { it.isNotBlank() } ?: return null
    return StepAnimation(effect, animation.optInt("duration_ms", 0), animation.optString("easing").ifBlank { "linear" })
}

private fun parseTrigger(trigger: JSONObject?): StepTrigger? {
    if (trigger == null) return null
    val type = trigger.optString("type").takeIf { it.isNotBlank() } ?: return null
    return StepTrigger(
        type = type,
        durationMs = trigger.optInt("duration_ms", -1).takeIf { it >= 0 },
        action = trigger.optString("action").takeIf { it.isNotBlank() },
    )
}

private fun parseNarration(narration: JSONObject?): StepNarration? {
    if (narration == null) return null
    val text = narration.optString("text").takeIf { it.isNotBlank() } ?: return null
    return StepNarration(text, narration.optString("language").ifBlank { "en-US" })
}

private fun parseSuggestedPrompt(suggestedPrompt: JSONObject?): StepSuggestedPrompt? {
    if (suggestedPrompt == null) return null
    val text = suggestedPrompt.optString("text").takeIf { it.isNotBlank() } ?: return null
    return StepSuggestedPrompt(text)
}
