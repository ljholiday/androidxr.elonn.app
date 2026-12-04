package com.elonn.androidxr.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
 * This Runtime's own first spatial animation/highlight primitives -- none existed anywhere in
 * this repo before (confirmed by grep per decision.androidxr_presentation_sequence_architecture_
 * 20261203, agents.elonn.com #914). Reads only a step's own populated primitive fields; never a
 * hardcoded per-step/per-id branch.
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
 * outline_pulse (demo.elonn.local's InvestorPitchSequence.php, step.highlight_panel_2_narrate):
 * a slow, continuous pulsing border, applied to whichever already-open Carry window's own
 * SpatialPanel the current step names as its target -- never a separate overlay element, so it
 * always tracks that window's own real position/size, including after the member drags or
 * resizes it.
 */
@Composable
fun Modifier.presentationHighlight(active: Boolean): Modifier {
    if (!active) return this
    val infinite = rememberInfiniteTransition(label = "presentationHighlight")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "presentationHighlightPulse",
    )
    return this.border(
        width = (1.5 + pulse * 2.5).dp,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f + pulse * 0.4f),
        shape = RoundedCornerShape(com.elonn.androidxr.ElonnRadius.panel),
    )
}

/**
 * Renders a "target": {"kind": "asset", ...} step (demo.elonn.local's logo_intro/narrate_intro/
 * logo_move_reveal_entry) as its own independent Subspace, fading/moving per the current step's
 * own animation primitive. There is no bundled Elonn wordmark image in this app yet (confirmed:
 * app/src/main/res has no drawable/mipmap resources at all) -- this renders an honest placeholder
 * text card, not a fabricated graphic, until a real asset is supplied and wired in by ref.
 * Position/alpha persist across a step with no target at all (e.g. narrate_intro, which only
 * narrates) -- the asset stays exactly where the last step that moved it left it.
 */
@Composable
fun PresentationAssetCard(controller: PresentationController) {
    val step = controller.currentStep ?: return
    val assetSteps = controller.sequence?.steps?.filter { it.target?.kind == "asset" } ?: return
    if (assetSteps.isEmpty()) return
    // The most recent asset-targeting step at or before the current index -- keeps the card in
    // place during an in-between step (narration-only) with no target of its own.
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
 * A step's fade_in (demo.elonn.local's step.present_panel_1/2/3) on an object-kind target applies
 * to the already-open Carry window World placed for it -- never a separate element, so the
 * animation always matches that window's own real position. Alpha settles at 1 immediately once
 * the step named here stops being current (an entrance effect, not a steady-state toggle); any
 * other effect, or no match at all, renders at full opacity with no animation.
 */
@Composable
fun rememberPresentationEntranceAlpha(objectId: String, step: PresentationStep?): Float {
    val targetsThis = step?.target?.ref == objectId && step?.animation?.effect == "fade_in"
    val alpha = remember(objectId) { Animatable(if (targetsThis) 0f else 1f) }
    LaunchedEffect(step?.id, targetsThis) {
        if (targetsThis) {
            alpha.animateTo(1f, tween(step?.animation?.durationMs ?: 0))
        } else if (alpha.value < 1f) {
            alpha.snapTo(1f)
        }
    }
    return alpha.value
}

/**
 * The current step's own narration text, if it has one -- shown in Entry's body (same slot
 * Demo.kt's DemoInstructionBanner occupied), the one place guaranteed visible in both Home and
 * Full Space. No "Begin" control: unlike the old hidden adb-only walkthrough, this sequence starts
 * automatically the moment its demo.presentation Object appears, and has no per-step instruction
 * text to read separately from the narration itself -- captions, not directions.
 */
@Composable
fun PresentationNarrationBanner(controller: PresentationController, modifier: Modifier = Modifier) {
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
