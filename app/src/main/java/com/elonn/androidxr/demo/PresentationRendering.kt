package com.elonn.androidxr.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.width

/**
 * This Runtime's own first spatial animation primitives -- none existed anywhere in this repo
 * before (confirmed by grep per decision.androidxr_guided_walkthrough_20261204, supersedes
 * decision.androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914). Reads
 * only a beat's own populated primitive fields; never a hardcoded per-beat/per-id branch.
 *
 * The superseded version of this file also had `presentationHighlight` (an outline-pulse
 * modifier) and `rememberPresentationEntranceAlpha`, both keyed on a beat's `target.ref`
 * matching a specific already-open Object's id. Under the new beat vocabulary no beat ever
 * names a pre-known Object id (a beat only reacts to the generic *kind* of thing the member
 * did), so there is nothing left for either function to key off of -- removed rather than kept
 * unused.
 */

/**
 * Subspace's offset() modifier (SpatialCarryLayer's own `(index * 40).dp` staggering) takes Dp,
 * not real-world meters -- there is no existing meters-to-dp convention anywhere in this app to
 * reuse (Space markers are placed by a completely different mechanism: GPS bearing/distance via
 * real SceneCore Anchors, not a Subspace offset). This constant is a documented approximation,
 * not a verified one -- confirmed real-world scale on the Aura is plan verification step 5, not
 * done yet. Treat the resulting layout as directionally correct, not pixel/metrically exact,
 * until that on-device pass happens.
 */
private const val DP_PER_METER = 200f

fun StepPosition.toSubspaceOffset(): Pair<Dp, Dp> = (x.toFloat() * DP_PER_METER).dp to (z.toFloat() * DP_PER_METER).dp

/**
 * Renders a "target": {"kind": "asset", ...} beat (demo.elonn.local's welcome_logo/
 * welcome_narrate/welcome_reveal_entry) as its own independent Subspace, fading/moving per the
 * current beat's own animation primitive. There is no bundled Elonn wordmark image in this app
 * yet (confirmed: app/src/main/res has no drawable/mipmap resources at all) -- this renders an
 * honest placeholder text card, not a fabricated graphic, until a real asset is supplied and
 * wired in by ref. Position/alpha persist across a beat with no target at all (e.g.
 * welcome_narrate, which only narrates) -- the asset stays exactly where the last beat that
 * moved it left it.
 */
@Composable
fun PresentationAssetCard(controller: GuideController) {
    val step = controller.currentStep ?: return
    val assetSteps = controller.sequence?.steps?.filter { it.target?.kind == "asset" } ?: return
    if (assetSteps.isEmpty()) return
    // The most recent asset-targeting beat at or before the current index -- keeps the card in
    // place during an in-between beat (narration-only) with no target of its own.
    val activeAssetStep = controller.sequence?.steps
        ?.take(controller.currentStepIndex + 1)
        ?.lastOrNull { it.target?.kind == "asset" } ?: return
    val position = activeAssetStep.position ?: return

    val alpha = remember { Animatable(0f) }
    val (offsetX, offsetZ) = position.toSubspaceOffset()

    LaunchedEffect(activeAssetStep.id) {
        val animation = activeAssetStep.animation
        val durationMs = animation?.durationMs ?: 0
        when (animation?.effect) {
            "fade_in" -> alpha.animateTo(1f, tween(durationMs))
            "fade_out" -> alpha.animateTo(0f, tween(durationMs))
            "move" -> if (alpha.value < 1f) alpha.animateTo(1f, tween(durationMs))
            else -> alpha.snapTo(1f)
        }
    }

    // fade_out leaves the card at alpha 0 -- stop rendering it at all once it's fully gone, same
    // as any other closed presentation element.
    if (step.animation?.effect == "fade_out" && step.id == activeAssetStep.id && alpha.value <= 0f) return

    Subspace {
        SpatialPanel(modifier = SubspaceModifier.offset(x = offsetX, z = offsetZ).width(220.dp)) {
            Surface(
                modifier = Modifier.alpha(alpha.value).widthIn(max = 220.dp),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    "Elonn",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(com.elonn.androidxr.ElonnSpacing.sm),
                )
            }
        }
    }
}

/**
 * The current beat's own narration text, if it has one -- shown in Entry's body (same slot
 * Demo.kt's DemoInstructionBanner occupied), the one place guaranteed visible in both Home and
 * Full Space. No "Begin" control: unlike the old hidden adb-only walkthrough, this sequence starts
 * automatically the moment its demo.presentation Object appears, and has no per-beat instruction
 * text to read separately from the narration itself -- captions, not directions.
 */
@Composable
fun PresentationNarrationBanner(controller: GuideController, modifier: Modifier = Modifier) {
    val step = controller.currentStep ?: return
    val text = step.narration?.text ?: return
    Surface(
        modifier = modifier.widthIn(max = 360.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(com.elonn.androidxr.ElonnRadius.panel),
    ) {
        Row(modifier = Modifier.padding(com.elonn.androidxr.ElonnSpacing.sm)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
