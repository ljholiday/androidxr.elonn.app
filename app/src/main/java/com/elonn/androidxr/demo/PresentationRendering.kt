package com.elonn.androidxr.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp

/**
 * This Runtime's own presentation-beat rendering (decision.androidxr_guided_walkthrough_20261204).
 * Reads only a beat's own populated primitive fields; never a hardcoded per-beat/per-id branch.
 *
 * In Home Space the entirety of the app lives inside the one Entry/Results panel -- there is no
 * second floating element. The welcome beats' content renders inline, as the demo.presentation
 * Object's own Carry body (see MainActivity.kt's CarryObjectBodyContent), the same way every
 * other Object's content renders -- what the member sees opening that one Finding is the whole
 * of what there is, not a summary while something else happens elsewhere. `target.position`/
 * `frame` are accordingly unused here; they remain real, general Resource vocabulary (README.md)
 * for a Runtime that can genuinely place content in 3D space, which this rendering path does not
 * attempt. No beat ever names a pre-known Object id -- a beat only reacts to the generic *kind*
 * of thing the member did -- so nothing here keys off a specific already-open Object's id.
 */

/**
 * Manual forward/back controls shown above every beat's own content, in both
 * [DemoPresentationIntro] and [PresentationNarrationBanner] -- the only way any beat ever
 * advances (GuideController's own class doc); no beat auto-advances on its own. Back is
 * disabled on the very first beat; Forward has no such guard -- GuideController.onForwardPressed()
 * calling advance() past the last beat is exactly how the sequence already ends on its own.
 */
@Composable
private fun DemoNavHeader(controller: GuideController) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { controller.onBackPressed() }, enabled = controller.currentStepIndex > 0) {
            Text("‹ Back")
        }
        TextButton(onClick = { controller.onForwardPressed() }) {
            Text("Next ›")
        }
    }
}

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
        DemoNavHeader(controller)
        Text(
            "Elonn",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = com.elonn.androidxr.ElonnSpacing.sm).alpha(alpha.value),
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
 * The current beat's own narration text, if it has one -- shown in Entry's body, the one place
 * guaranteed visible in both Home and Full Space once the welcome phase is over. Silent while
 * [GuideController.activeAssetStep] is
 * non-null: that narration already shows once, inside [DemoPresentationIntro], never here too.
 * [DemoNavHeader] renders above the narration text itself -- the sequence starts the moment the
 * member opens the demo.presentation Finding, with no separate "Begin" control, but once running
 * the member steps forward or back explicitly; no beat ever advances on its own.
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
            DemoNavHeader(controller)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = com.elonn.androidxr.ElonnSpacing.sm))
        }
    }
}
