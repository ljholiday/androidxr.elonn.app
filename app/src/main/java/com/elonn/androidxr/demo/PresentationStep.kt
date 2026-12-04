package com.elonn.androidxr.demo

import com.elonn.androidxr.core.RuntimeState
import com.elonn.androidxr.core.WorldObject
import org.json.JSONObject

/**
 * Mirrors demo.elonn.local's presentation.sequence Resource exactly (decision.
 * androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914;
 * demo.elonn.local's InvestorPitchSequence.php is the ground truth for this shape). Every step is
 * an independent bag of optional presentation primitives, not a cue-type enum keyed to one script
 * -- PresentationController reads each step's own populated fields, never a hardcoded per-step
 * case. A second demonstration, from any Service, reuses this exact vocabulary with no Runtime
 * code change, provided it only uses primitives already implemented here.
 */
data class StepTarget(val kind: String, val ref: String)

data class ReferenceFrame(val type: String, val relativeTo: String?)

/** Already in the unit demo.elonn.local declares (meters); converted to Compose Dp only at the render site (PresentationRendering.kt), never here. */
data class StepPosition(val unit: String, val x: Double, val y: Double, val z: Double)

data class StepAnimation(val effect: String, val durationMs: Int, val easing: String)

data class StepInteraction(val target: StepTarget?, val type: String)

/** type is one of elapsed_time | completion_event | member_interaction (demo.elonn.local's presentation.sequence Resource doc). */
data class StepProgression(val type: String, val durationMs: Int?, val event: String?, val interactionRef: String?)

data class StepNarration(val text: String, val language: String)

data class PresentationStep(
    val id: String,
    val target: StepTarget?,
    val frame: ReferenceFrame?,
    val position: StepPosition?,
    val animation: StepAnimation?,
    val interaction: StepInteraction?,
    val progression: StepProgression?,
    val narration: StepNarration?,
    /** Canonical Action shape ({service, operation, object_id}), verbatim from the Resource -- this Runtime never constructs one itself, only relays what Demo already authored. */
    val operationInvocation: JSONObject?,
)

data class PresentationSequence(
    val objectId: String,
    val resourceId: String,
    val requiredCapabilities: List<String>,
    val steps: List<PresentationStep>,
)

/**
 * Builds a PresentationSequence from a demo.presentation Object already present in an ordinary
 * RuntimeState -- never fetched by a dedicated call (see PresentationController's own doc for why).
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
        interaction = parseInteraction(payload.optJSONObject("interaction")),
        progression = parseProgression(payload.optJSONObject("progression")),
        narration = parseNarration(payload.optJSONObject("narration")),
        operationInvocation = payload.optJSONObject("operation_invocation"),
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

private fun parseInteraction(interaction: JSONObject?): StepInteraction? {
    if (interaction == null) return null
    val type = interaction.optString("type").takeIf { it.isNotBlank() } ?: return null
    return StepInteraction(parseTarget(interaction.optJSONObject("target")), type)
}

private fun parseProgression(progression: JSONObject?): StepProgression? {
    if (progression == null) return null
    val type = progression.optString("type").takeIf { it.isNotBlank() } ?: return null
    return StepProgression(
        type = type,
        durationMs = progression.optInt("duration_ms", -1).takeIf { it >= 0 },
        event = progression.optString("event").takeIf { it.isNotBlank() },
        interactionRef = progression.optString("interaction_ref").takeIf { it.isNotBlank() },
    )
}

private fun parseNarration(narration: JSONObject?): StepNarration? {
    if (narration == null) return null
    val text = narration.optString("text").takeIf { it.isNotBlank() } ?: return null
    return StepNarration(text, narration.optString("language").ifBlank { "en-US" })
}
