package com.elonn.androidxr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.arcore.Anchor
import androidx.xr.arcore.AnchorCreateSuccess
import androidx.xr.arcore.ArDevice
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.AnchorSpace
import androidx.xr.scenecore.PanelEntity
import com.elonn.androidxr.core.Geo
import com.elonn.androidxr.core.PanelStore
import com.elonn.androidxr.core.WorldObject
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Space: real ARCore-for-Jetpack-XR markers, placed via GPS bearing/distance exactly as the old
 * classic-ARCore renderer did (Geo.kt/SpaceCamera.kt, both unchanged), but rendered through the
 * real Android XR spatial model instead of a hand-rolled GLSurfaceView/OpenGL camera-passthrough
 * renderer:
 *
 *   Session (createXrSession, DeviceTrackingMode.SPATIAL) -> real-world Pose computed from GPS
 *   bearing/distance -> Anchor.create -> AnchorSpace.create -> PanelEntity.create(parent =
 *   anchorSpace). Home Space confines an app to a single flat 2D panel and renders no spatial
 *   content whatsoever, confirmed live (entities created with zero errors, nothing appeared,
 *   until Full Space was requested) -- so this composable is only ever mounted once Full Space
 *   is already active. Requesting Full Space itself, and creating the session this needs, both
 *   now happen one level up in SpaceView: Full Space is member-requested (a "show me nearby"
 *   action), not automatic on launch (see SpaceView's own doc) -- placing an unrequested marker
 *   has no member to ask permission from before this composable would otherwise exist.
 *
 * No GLSurfaceView, no manual OpenGL, no per-frame Session.update() call anywhere here --
 * SceneCore owns rendering. See ArCoreCameraBridge.kt's createXrSession doc for why that
 * specifically matters (the prior Jetpack XR attempt crashed on-device from exactly that kind of
 * app-owned render loop).
 *
 * Markers are reconciled (not placed once): whenever the Space object set or the member's
 * location changes, new objects with a real [WorldObject.location] get a real Anchor + a real
 * PanelEntity rendering [markerContent]; objects no longer wanted are detached/disposed. Anchor
 * placement retries rather than assuming the first attempt succeeds: the device/head tracking
 * system frequently hasn't produced a valid tracked pose/timestamp yet in the moment right after
 * session creation (confirmed live via a real crash, XR_ERROR_TIME_INVALID /
 * AnchorRuntimeFailureException: "(time == 0) is not a valid time") -- the exact same race the
 * old renderer's reconcileAnchors doc already documented and solved by retrying, same lesson,
 * different API.
 */
@Composable
internal fun ArCoreSpace(
    session: Session,
    spaceObjects: List<WorldObject>,
    modifier: Modifier = Modifier,
    markerContent: @Composable (obj: WorldObject, distanceMeters: Double, modifier: Modifier) -> Unit,
    carry: CarryInputs,
    carryContent: @Composable (CarryInputs) -> Unit,
) {
    val activity = LocalContext.current as ComponentActivity
    val panelStore = remember { PanelStore(activity) }
    val location by rememberDeviceLocation()
    val headingDegrees by rememberDeviceHeading()
    val markersByObjectId = remember { mutableMapOf<String, PlacedMarker>() }
    // Closing a marker's chrome is local-only (Runtime presentation, no World call -- a Space
    // marker isn't an "opened" Carry Object with its own close semantics) -- so dismissal is
    // just a Runtime-side exclusion list, re-checked every reconcile pass same as any other
    // filter, not Dataset state.
    var dismissedMarkerIds by remember { mutableStateOf(setOf<String>()) }

    // The only place GPS/compass math runs: whenever the Space object set or the member's
    // location changes, reconcile which objects have a real Anchor+panel yet. Existing markers
    // are left completely untouched -- their pose is the Anchor's own tracked pose from here on.
    LaunchedEffect(session, spaceObjects, location?.latitude, location?.longitude, dismissedMarkerIds) {
        val fix = location ?: return@LaunchedEffect

        val withLocation = spaceObjects.filter { it.location != null && it.id !in dismissedMarkerIds }
        val wantedIds = withLocation.map { it.id }.toSet()

        val staleIds = markersByObjectId.keys - wantedIds
        for (id in staleIds) {
            markersByObjectId.remove(id)?.dispose()
        }

        for (obj in withLocation) {
            if (markersByObjectId.containsKey(obj.id)) continue
            val loc = obj.location ?: continue
            val bearing = Geo.bearingDegrees(fix.latitude, fix.longitude, loc.first, loc.second)
            val distance = Geo.distanceMeters(fix.latitude, fix.longitude, loc.first, loc.second)
            val marker = placeMarker(
                session, activity, panelStore, obj, distance, bearing, headingDegrees, markerContent,
                onDismiss = { dismissedMarkerIds = dismissedMarkerIds + obj.id },
            )
            if (marker != null) markersByObjectId[obj.id] = marker
        }
    }

    // Space markers stay where their anchors put them and turn toward the member every frame --
    // unrelated to Carry's own hosting below, which no longer shares this loop.
    LaunchedEffect(session) {
        while (true) {
            withFrameNanos {
                val devicePosition = ArDevice.getInstance(session).state.value.devicePose.translation
                for (marker in markersByObjectId.values) marker.faceToward(devicePosition)
            }
        }
    }

    // Carry is real Compose-for-XR entities, not a hand-rolled PanelEntity + per-frame setPose
    // loop (that approach produced an oversized, pitch/roll-coupled panel confirmed disorienting
    // live on XREAL Aura -- see SpatialCarryLayer's own doc for the full story and what replaced
    // it). Subspace/SpatialPanel need the session via LocalSession, which nothing upstream
    // provides here since this app creates its own XR session rather than using a standard XR
    // activity entry point.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.xr.compose.platform.LocalSession provides session,
    ) {
        carryContent(carry)
    }

    Box(modifier = modifier) {
        if (location == null) {
            Text("Waiting for a GPS fix...", modifier = Modifier.padding(16.dp))
        }
    }
}

/**
 * Radial distance, in meters, at which every Space marker is presented in SceneCore. A Runtime
 * presentation choice, not canonical data: Space placements carry a geographic location and
 * no distance unit (dev.elonn.local canonical placement/space docs).
 */
private const val SpacePresentationRadiusMeters = 3.0f

/**
 * Physical size of each Space marker panel, in meters. The marker's text is laid out in density
 * units, so a fixed physical panel makes that text's apparent size depend on the layout's pixel
 * count. At the 3 m radius, 0.8 m × 0.43 m (about 15° × 8° of view) keeps the title and distance
 * legible while leaving the marker clear of the centre of view.
 */
private val SpaceMarkerSizeMeters = FloatSize2d(0.8f, 0.43f)

/**
 * Unit horizontal direction the device faces, as (x, z). Straight up or down there is no
 * horizontal facing, so the fallback is -Z, the default forward.
 */
private fun horizontalForward(forward: Vector3): Pair<Float, Float> {
    val length = sqrt(forward.x * forward.x + forward.z * forward.z)
    return if (length < 1e-4f) 0f to -1f else (forward.x / length) to (forward.z / length)
}

/**
 * Elevation, in radians, of a place on the Earth's surface seen from sea level at a great-circle
 * distance, on a spherical Earth. Negative means below the horizon. The member's eye height is
 * negligible at this scale and is treated as zero.
 */
private fun earthElevationRadians(distanceMeters: Double): Double {
    val radius = Geo.EARTH_RADIUS_METERS
    val centralAngle = distanceMeters / radius
    return atan2(radius * cos(centralAngle) - radius, radius * sin(centralAngle))
}

/**
 * One Space marker. Its position is fixed in the world by its anchor. Its orientation is not: it
 * is re-aimed at the member every frame, so the marker reads as a sign on the horizon that the
 * member moves around, not as a panel attached to the view (Carry does that; Space does not).
 */
private class PlacedMarker(
    private val anchor: Anchor,
    private val panel: PanelEntity,
    private val anchorPosition: Vector3,
) {
    fun faceToward(devicePosition: Vector3) {
        val toX = devicePosition.x - anchorPosition.x
        val toY = devicePosition.y - anchorPosition.y
        val toZ = devicePosition.z - anchorPosition.z
        val yaw = Math.toDegrees(atan2(toX.toDouble(), toZ.toDouble())).toFloat()
        val pitch = Math.toDegrees(-atan2(toY.toDouble(), sqrt((toX * toX + toZ * toZ).toDouble()))).toFloat()
        panel.setPose(Pose(Vector3(0f, 0f, 0f), Quaternion.fromEulerAngles(pitch, yaw, 0f)))
    }

    fun dispose() {
        // Entity.dispose() is deprecated -- entities are reclaimed automatically once detached
        // from the scene graph via parent = null, confirmed via a real compiler warning.
        panel.parent = null
        anchor.detach()
    }
}

/**
 * Places one real Anchor + PanelEntity for a single Space object, at a Pose computed once from
 * the device's current forward direction rotated by (bearing - headingDegrees) and scaled by
 * SpacePresentationRadiusMeters -- the same bearing calibration xreal.elonn.app's ArFieldRenderer.cs and the old
 * classic-ARCore renderer both use: establish which direction in the tracking space's local
 * coordinates corresponds to true north (by rotating the device's own current forward direction
 * back by the live compass heading), then rotate further by the object's real-world bearing.
 * The radial distance is SpacePresentationRadiusMeters, not the real distance: bearing is
 * geographically true, radius is presentation (see that constant).
 *
 * Retries up to 20 times (300ms apart): the device/head tracking system frequently hasn't
 * produced a valid tracked pose/timestamp yet in the moment right after session creation --
 * confirmed live via a real crash (XR_ERROR_TIME_INVALID / AnchorRuntimeFailureException).
 */
private suspend fun placeMarker(
    session: Session,
    activity: ComponentActivity,
    panelStore: PanelStore,
    obj: WorldObject,
    distanceMeters: Double,
    bearingDegrees: Double,
    headingDegrees: Double,
    markerContent: @Composable (obj: WorldObject, distanceMeters: Double, modifier: Modifier) -> Unit,
    onDismiss: () -> Unit,
): PlacedMarker? {
    var attempts = 0
    while (attempts < 20) {
        attempts++
        try {
            val devicePose = ArDevice.getInstance(session).state.value.devicePose
            val forward = devicePose.rotation * Vector3(0f, 0f, -1f)
            val (forwardX, forwardZ) = horizontalForward(forward)

            val relativeRadians = Math.toRadians(bearingDegrees - headingDegrees)
            val cosA = cos(relativeRadians).toFloat()
            val sinA = sin(relativeRadians).toFloat()
            // Same rotation-sign convention as the old renderer's placeAnchor: real-world
            // bearing increases clockwise viewed from above, so a positive bearing offset must
            // rotate forward's -Z component toward +X, not -X -- a naively-ported left-handed
            // rotation sign put a "15 right" test marker far to the left instead, caught live
            // on-device in the classic-ARCore renderer this replaces.
            val directionX = forwardX * cosA - forwardZ * sinA
            val directionZ = forwardX * sinA + forwardZ * cosA

            // True geography sets the direction. The member's bearing gives the horizontal
            // heading; the Earth's curvature for the real great-circle distance gives the
            // elevation, so a distant place sits below the horizon as it would in the world.
            // Geographic distance stays data: the marker sits at a fixed presentation radius, and
            // the real distance still reaches markerContent via distanceMeters.
            val elevation = earthElevationRadians(distanceMeters)
            val radius = SpacePresentationRadiusMeters
            val horizontalScale = (cos(elevation) * radius).toFloat()
            val anchorPosition =
                Vector3(
                    devicePose.translation.x + directionX * horizontalScale,
                    devicePose.translation.y + (sin(elevation) * radius).toFloat(),
                    devicePose.translation.z + directionZ * horizontalScale,
                )
            val anchorPose = Pose(anchorPosition, Quaternion.fromEulerAngles(0f, 0f, 0f))

            // The panel faces the member: its front turns toward the device's position.
            val toMemberX = devicePose.translation.x - anchorPosition.x
            val toMemberY = devicePose.translation.y - anchorPosition.y
            val toMemberZ = devicePose.translation.z - anchorPosition.z
            val facing =
                Quaternion.fromEulerAngles(
                    pitch = Math.toDegrees(-atan2(toMemberY.toDouble(), sqrt((toMemberX * toMemberX + toMemberZ * toMemberZ).toDouble()))).toFloat(),
                    yaw = Math.toDegrees(atan2(toMemberX.toDouble(), toMemberZ.toDouble())).toFloat(),
                    roll = 0f,
                )

            // Anchor.create returns a sealed AnchorResult (AnchorCreateSuccess /
            // AnchorCreateResourcesExhausted / AnchorCreateTrackingUnavailable) for some failure
            // modes, but can also throw (e.g. AnchorRuntimeFailureException) for others --
            // confirmed via javap against the real arcore-1.0.0-rc01.aar and a real on-device
            // crash, not guessed.
            when (val result = Anchor.create(session, anchorPose)) {
                is AnchorCreateSuccess -> {
                    val anchor = result.anchor
                    val anchorSpace = AnchorSpace.create(session, anchor)
                    val composeView =
                        ComposeView(activity).apply {
                            // PanelEntity hosts this View outside the ordinary Activity view
                            // hierarchy, so it never inherits a ViewTreeLifecycleOwner the way a
                            // normal activity-attached view would -- confirmed via a real crash
                            // (IllegalStateException: ViewTreeLifecycleOwner not found) without
                            // this. The Activity itself is a LifecycleOwner/ViewModelStoreOwner/
                            // SavedStateRegistryOwner, so it can serve as all three directly.
                            setViewTreeLifecycleOwner(activity)
                            setViewTreeViewModelStoreOwner(activity)
                            setViewTreeSavedStateRegistryOwner(activity)
                            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                            // This panel is hosted outside the Activity's theme, so it must apply
                            // ElonnTheme itself. Without it the marker falls back to the default
                            // light Material scheme: a white box with dark text.
                            //
                            // Deliberately deferred: the marker's own card content (markerContent)
                            // isn't redesigned here -- only real chrome (title header, Collapse/
                            // Expand, Close) wraps it, via the same SpatialFloatingWindow Carry
                            // windows already use. Close is local-only (see ArCoreSpace's
                            // dismissedMarkerIds doc); Collapse/Expand is that composable's
                            // existing built-in behavior, free with closable = true.
                            setContent {
                                ElonnTheme {
                                    SpatialFloatingWindow(
                                        panelId = "space-marker-${obj.id}",
                                        store = panelStore,
                                        closable = true,
                                        onClosed = onDismiss,
                                        header = { _, _ ->
                                            Text(
                                                obj.title.ifBlank { "Place" },
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f),
                                            )
                                        },
                                        body = { markerContent(obj, distanceMeters, Modifier.fillMaxWidth()) },
                                    )
                                }
                            }
                        }
                    val panel =
                        PanelEntity.create(
                            session,
                            composeView,
                            SpaceMarkerSizeMeters,
                            "space-marker-${obj.id}",
                            Pose(Vector3(0f, 0f, 0f), facing),
                            anchorSpace,
                        )
                    return PlacedMarker(anchor, panel, anchorPosition)
                }
                else -> {
                    delay(300)
                }
            }
        } catch (e: Exception) {
            delay(300)
        }
    }
    return null
}
