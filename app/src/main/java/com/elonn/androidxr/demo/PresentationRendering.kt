package com.elonn.androidxr.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp

/**
 * This Runtime's own first presentation-beat rendering (confirmed by grep per decision.
 * androidxr_guided_walkthrough_20261204, supersedes decision.
 * androidxr_presentation_sequence_architecture_20261203, agents.elonn.com #914). Reads only a
 * beat's own populated primitive fields; never a hardcoded per-beat/per-id branch.
 *
 * An earlier version of [DemoPresentationIntro] (then named PresentationAssetCard) rendered the
 * welcome asset beats as their own independent Subspace, positioned by `target.position`
 * converted from meters to Dp. Explicit correction this session: in Home Space the entirety of
 * the app lives inside the one Entry/Results panel -- there is no second floating element, and a
 * Subspace does not even render anything there (it is a Full Space-only concept), which is why
 * that card was only ever visible by coincidence, during an unrelated Full Space test. The welcome
 * beats' content now renders inline, as the demo.presentation Object's own Carry body (see
 * MainActivity.kt's CarryObjectBodyContent), the same way every other Object's content renders --
 * what the member sees opening that one Finding is the whole of what there is, not a summary
 * while something else happens elsewhere. `target.position`/`frame` are accordingly unused here;
 * they remain real, general Resource vocabulary (README.md) for a Runtime that can genuinely
 * place content in 3D space, which this rendering path no longer attempts.
 *
 * The superseded version of this file also had `presentationHighlight` (an outline-pulse
 * modifier) and `rememberPresentationEntranceAlpha`, both keyed on a beat's `target.ref`
 * matching a specific already-open Object's id. Under the new beat vocabulary no beat ever
 * names a pre-known Object id (a beat only reacts to the generic *kind* of thing the member
 * did), so there is nothing left for either function to key off of -- removed rather than kept
 * unused.
 */

/**
 * The welcome/intro beats' own content (demo.elonn.local's welcome_logo/welcome_narrate/
 * welcome_reveal_entry), rendered as the demo.presentation Object's own Carry body while
 * [GuideController.activeAssetStep] is non-null -- plain inline content, not a separate panel.
 * There is no bundled Elonn wordmark image in this app yet (confirmed: app/src/main/res has no
 * drawable/mipmap resources at all) -- this is an honest placeholder, not a fabricated graphic,
 * until a real asset is supplied and wired in by ref. The current beat's own narration, if any,
 * renders directly below it -- PresentationNarrationBanner stays silent for the same beats, so
 * this is the only place narration shows during the welcome phase.
 */
@Composable
fun DemoPresentationIntro(controller: GuideController) {
    val activeAssetStep = controller.activeAssetStep ?: return
    val step = controller.currentStep

    val alpha = remember { Animatable(0f) }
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

    Column(modifier = Modifier.padding(com.elonn.androidxr.ElonnSpacing.sm)) {
        Text(
            "Elonn",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.alpha(alpha.value),
        )
        step?.narration?.let { narration ->
            Text(
                narration.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = com.elonn.androidxr.ElonnSpacing.sm),
            )
        }
    }
}

/**
 * The current beat's own narration text, if it has one -- shown in Entry's body (same slot
 * Demo.kt's DemoInstructionBanner occupied), the one place guaranteed visible in both Home and
 * Full Space once the welcome phase is over. Silent while [GuideController.activeAssetStep] is
 * non-null: that narration already shows once, inside [DemoPresentationIntro], never here too.
 * No "Begin" control: the sequence starts the moment the member opens the demo.presentation
 * Finding, and has no per-beat instruction text to read separately from the narration itself --
 * captions, not directions. The one exception is a continue_button-triggered beat (see
 * [GuideController]'s class doc): there, advancing depends on an explicit tap here rather than
 * on detecting the member's own action, so a Continue control renders below the narration.
 */
@Composable
fun PresentationNarrationBanner(controller: GuideController, modifier: Modifier = Modifier) {
    if (controller.activeAssetStep != null) return
    val step = controller.currentStep ?: return
    val text = step.narration?.text ?: return
    Surface(
        modifier = modifier.widthIn(max = 360.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(com.elonn.androidxr.ElonnRadius.panel),
    ) {
        Column(modifier = Modifier.padding(com.elonn.androidxr.ElonnSpacing.sm)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (step.trigger?.type == "continue_button") {
                Button(
                    onClick = { controller.onContinuePressed() },
                    modifier = Modifier.padding(top = com.elonn.androidxr.ElonnSpacing.sm),
                ) {
                    Text("Continue")
                }
            }
        }
    }
}
