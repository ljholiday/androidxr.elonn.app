package com.elonn.androidxr.core

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "ElonnWorldClient"

class WorldAuthRequiredException : Exception()
class WorldUnavailableException(message: String) : Exception(message)

/**
 * A single POST /world/call request. Mirrors xreal.elonn.app's
 * WorldCallRequest -- operation + free-text input, plus the optional pieces
 * World's Call envelope carries: an action's operation_invocation to dispatch,
 * the opened/selected Object a call is scoped to (originObject), and the
 * currently-selected Object id, which World reads as "open this Finding"
 * (context.focus.object_id).
 */
data class WorldCallRequest(
    val operation: String,
    val inputText: String = "",
    val operationInvocation: JSONObject? = null,
    val originObject: String? = null,
    val selectedObjectId: String? = null,
    // world.focus_region (dev.elonn canonical/context.md, "Recognized detail: region focus"):
    // which region of originObject to focus. Mirrors unity.elonn.app's WorldCallRequest.Region /
    // web.elonn.local's world-client.js content.region.
    val region: String? = null,
    // world.focus_member (dev.elonn canonical/context.md, "Recognized detail: member focus"):
    // which member already listed in originObject's own entry.members to focus in place --
    // the generalization of region above from a document's own regions to any known member
    // (a message, a video) that needs no Service call to display.
    val member: String? = null,
    // The member's real current position, for "nearby" queries (Maps/Find) to search around --
    // mirrors unity.elonn.app's WorldCallRequest.Origin/RadiusMeters exactly (same content.origin
    // {latitude, longitude} + content.radius_meters shape). Confirmed missing live: every call
    // from this Runtime previously omitted this entirely, so a real "coffee shops nearby" search
    // came back with a Dataset-level error (World had no origin to search from) even though the
    // device's own real GPS fix was available the whole time (Space markers already use it,
    // ArCorePassthrough.kt's rememberDeviceLocation/Geo). Attached by MainActivity.kt's
    // performCall whenever a location is available, not per call site -- same as Unity.
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int? = null,
)

/**
 * Talks to exactly one endpoint: POST /world/call. World has no other routes.
 * Mirrors xreal.elonn.app's WorldClient.cs -- same Call envelope shape, same
 * headers. The renderer and capabilities are reported as this build presents them:
 * a headset declares "headset" and the Space markers it renders, a phone declares
 * "phone" and only what the phone presentation renders.
 */
class WorldClient(
    // Declared to World on every Call. It must name the presentation this build actually renders
    // ("headset" or "phone"), so World composes content this device can show.
    private val renderer: String,
    // This install's own locally generated, persisted environment id (HostnameStore) -- required
    // on every Call so World can scope this environment's World Dataset independently of every
    // other one this member uses (dev.elonn canonical/context.md, Runtime environment identity).
    private val hostname: String,
    // OkHttp's own default (10s connect/read/write) genuinely isn't enough -- a real
    // world.compose search ("cars") took just over 11s and got cut off by it live on-device.
    private val http: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build(),
) {

    suspend fun call(token: String, datasetId: String?, threadId: String?, request: WorldCallRequest): JSONObject {
        val envelope = JSONObject().apply {
            put("id", "call:runtime:${RuntimeConfig.RUNTIME_ID}:${System.currentTimeMillis()}")
            put("content", JSONObject().apply {
                put("operation", request.operation)
                put("input", JSONObject().apply {
                    put("type", "text")
                    put("text", request.inputText)
                })
                if (request.operationInvocation != null) {
                    put("operation_invocation", request.operationInvocation)
                }
                if (!request.region.isNullOrBlank()) {
                    put("region", request.region)
                }
                if (!request.member.isNullOrBlank()) {
                    put("member", request.member)
                }
                if (request.latitude != null && request.longitude != null) {
                    put(
                        "origin",
                        JSONObject().apply {
                            put("latitude", request.latitude)
                            put("longitude", request.longitude)
                        },
                    )
                }
                if (request.radiusMeters != null) {
                    put("radius_meters", request.radiusMeters)
                }
            })
            put("context", JSONObject().apply {
                put("runtime", JSONObject().apply {
                    put("id", RuntimeConfig.RUNTIME_ID)
                    put("hostname", hostname)
                    put("version", RuntimeConfig.VERSION)
                    put("renderer", renderer)
                    put("capabilities", JSONObject().apply {
                        put("dock", false)
                        put("surface_stacks", false)
                        // Real Space markers (GPS-placed Anchor + PanelEntity via Jetpack XR,
                        // see ArCorePassthrough.kt) are actually implemented now -- this was
                        // correctly false while this Runtime was only a flat 2D screen with no
                        // Space rendering at all, but leaving it false now under-reports real
                        // capability and likely causes World to omit Space placements entirely.
                        put("space_markers", true)
                        put("pointer_input", true)
                        put("stereo_rendering", false)
                        put("headset_mode", renderer == "headset")
                        // Real spatial UI chrome (animated placement, pulsing highlight, native
                        // move/resize gesture observation -- demo/PresentationRendering.kt) is
                        // actually implemented now -- this was correctly false while none of that
                        // existed (confirmed by grep before it was built), but leaving it false now
                        // under-reports real capability and keeps demo.elonn.local's
                        // presentation.sequence permanently unservable to this Runtime. Gated to
                        // headset the same way headset_mode is: the phone presentation never
                        // implemented these primitives and isn't claiming to here.
                        put("spatial_ui", renderer == "headset")
                        put("hand_input", false)
                        // Native audio playback (NativeAudioPlayer, MainActivity.kt) is now
                        // implemented -- general-purpose, not keyed to Demo or any one Service --
                        // this Runtime previously had none at all (confirmed by grep before it
                        // was built: only WebView-embed media worked). Declared true from
                        // compileDebugKotlin + testDebugUnitTest verification only; no connected
                        // device this session, so on-headset playback itself is unconfirmed.
                        put("native_audio_playback", true)
                    })
                })
                put("scope", "default")
                put("runtime_state", JSONObject().apply {
                    put("dataset_id", datasetId ?: JSONObject.NULL)
                    if (!request.originObject.isNullOrBlank()) {
                        put("origin_object", request.originObject)
                    }
                })
                put("focus", JSONObject().apply {
                    if (!request.selectedObjectId.isNullOrBlank()) {
                        put("object_id", request.selectedObjectId)
                    }
                })
                // Carries the Thread this Call continues (dev.elonn canonical/thread.md,
                // web.elonn.local's world-client.js parity). Omitted entirely (never sent as "")
                // when the Runtime has none yet -- a Call with no thread_id always starts a new,
                // independent Thread; this client must never fabricate or guess one.
                if (!threadId.isNullOrBlank()) {
                    put("thread_id", threadId)
                }
            })
        }

        Log.d(TAG, "-> ${request.operation} (origin=${request.originObject}, selected=${request.selectedObjectId})")
        val body = envelope.toString().toRequestBody("application/json".toMediaType())
        val httpRequest = Request.Builder()
            .url("${RuntimeConfig.WORLD_BASE_URL}/world/call")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("Cookie", "elonn_api_token=$token")
            .post(body)
            .build()

        return withContext(Dispatchers.IO) {
            try {
                http.newCall(httpRequest).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    Log.d(TAG, "<- ${response.code} for ${request.operation} (${text.length} bytes)")
                    if (response.code == 401) throw WorldAuthRequiredException()
                    if (!response.isSuccessful) {
                        throw WorldUnavailableException("World request failed: ${response.code} $text")
                    }
                    if (text.isBlank()) JSONObject() else JSONObject(text)
                }
            } catch (e: Exception) {
                Log.e(TAG, "call failed for ${request.operation}", e)
                throw e
            }
        }
    }
}
