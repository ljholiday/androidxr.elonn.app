package com.elonn.androidxr

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.elonn.androidxr.core.AuthClient
import com.elonn.androidxr.core.FindingEntry
import com.elonn.androidxr.core.FormContent
import com.elonn.androidxr.core.compactBodyText
import com.elonn.androidxr.core.firstImageMediaResource
import com.elonn.androidxr.core.mediaAutoplayRequested
import com.elonn.androidxr.core.mediaLoopRequested
import com.elonn.androidxr.core.parseCanonicalHexColor
import com.elonn.androidxr.core.presentationLayout
import com.elonn.androidxr.core.speechRequestedNodes
import com.elonn.androidxr.core.HostnameStore
import com.elonn.androidxr.core.PanelStore
import com.elonn.androidxr.core.RuntimeAction
import com.elonn.androidxr.core.RuntimeInterpreter
import com.elonn.androidxr.core.RuntimeState
import com.elonn.androidxr.core.TokenStore
import com.elonn.androidxr.core.WorldAuthRequiredException
import com.elonn.androidxr.core.WorldCallRequest
import com.elonn.androidxr.core.WorldClient
import com.elonn.androidxr.core.WorldCollection
import com.elonn.androidxr.core.WorldObject
import com.elonn.androidxr.core.WorldResource
import com.elonn.androidxr.core.Narrator
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.movable
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.resizable
import androidx.xr.compose.subspace.layout.width
import androidx.xr.runtime.Session
import androidx.xr.scenecore.scene
import com.elonn.androidxr.core.createXrSession

/**
 * The native Android XR runtime spike (decision.native_android_xr_candidate_runtime_20260924,
 * next_step.native_android_field_spike_20260924 on agents.elonn.com). A Runtime
 * owns presentation only -- it never decides what exists, only shows what
 * World's Dataset says exists (CLAUDE.md's Runtime definition; xreal.elonn.app's
 * RuntimeInterpreter is the reference this mirrors). Nothing here is Space-loop-
 * specific UI logic invented for this app: the login form renders generically
 * from an action's argument schema, and the Space screen renders generically
 * from Objects/Actions/Placements/Findings, same as every other Runtime.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Without this, Android reserves the status/navigation bars as solid
        // opaque chrome outside the app's own drawable area -- the "white
        // area on the bottom of the screen" caught live on-device. Space's
        // camera background is meant to be full-bleed; SpaceView insets the
        // interactive layer (Entry, Carry windows) itself so they still land
        // in the safe-drawing area, not under the status/navigation bars.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // setDecorFitsSystemWindows alone stops reserving layout space for
        // the bars but leaves their own background opaque -- this device's
        // 3-button nav bar was still a solid light strip after the first
        // fix, caught live on-device. Transparent backgrounds let the camera
        // feed show through them instead of sitting behind a painted bar.
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        // The Activity theme (Theme.Material.Light.NoActionBar) paints an opaque window
        // background behind everything. In Full Space that covers the user's whole view, so
        // the window itself must be transparent too, not just the Compose root below.
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        setContent {
            ElonnTheme {
                // Transparent so the world shows through. contentColor is set explicitly: a
                // transparent Surface otherwise resets it, and all text falls back to black.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    ElonnApp()
                }
            }
        }
    }
}

private sealed interface Screen {
    data object Loading : Screen
    data class Login(val action: JSONObject, val error: String? = null) : Screen
    data class Space(val state: RuntimeState) : Screen
    data class Failed(val message: String) : Screen
}

/** Matches unity.elonn.app's RuntimeModels.cs default (RadiusMeters = 500); not configurable yet. */
private const val DefaultRadiusMeters = 500

@Composable
private fun ElonnApp() {
    val context = LocalContext.current
    val narrator = remember { Narrator(context) }
    DisposableEffect(Unit) { onDispose { narrator.shutdown() } }
    // Any Object's own content.narration gets spoken when it first appears in Carry -- a general
    // Runtime primitive (Narrator.kt's own class doc), not something keyed to any one Service.
    // Deduped by object id so a re-render of the same carried Object never re-triggers it.
    var lastNarratedObjectId by remember { mutableStateOf<String?>(null) }
    // A content.body node's own behavior.speech (dev.elonn canonical/object.md, Behavior) --
    // distinct from content.narration above: a node-level request any Service may make on
    // any text-bearing node. Fires on transition, never on presence (Trigger semantics, same
    // section): keyed by the containing Object's id together with the node's own text, so a
    // redelivered, unchanged request never speaks twice.
    val spokenBehaviorKeys = remember { mutableSetOf<String>() }
    val auth = remember { AuthClient() }
    val world = remember {
        WorldClient(
            renderer = if (usesSpatialSpacePresentation(context)) "headset" else "phone",
            hostname = HostnameStore(context).get(),
        )
    }
    val tokenStore = remember { TokenStore(context) }
    val scope = rememberCoroutineScope()
    // The member's real current position, attached to every World call below (performCall) --
    // mirrors unity.elonn.app's ElonnRuntimeApp.PerformCall, which does the same unconditionally
    // whenever a location is available, not only for calls that look like a "nearby" search.
    val currentLocation by rememberDeviceLocation()

    var screen by remember { mutableStateOf<Screen>(Screen.Loading) }
    var token by remember { mutableStateOf<String?>(null) }
    // A World Call is in flight -- surfaced next to Go (a small spinner) so tapping Go gives some
    // immediate sign something is happening, not just a silent wait for the next Dataset to
    // arrive.
    var isBusy by remember { mutableStateOf(false) }
    // Bumped once a world.compose search Call completes (success or failure) or a world.clear
    // completes -- EntryResultsWindow uses a change in this to force the Results pane open, so a
    // fresh search (or its error), or an explicit Clear, is never left hidden behind an
    // already-collapsed pane (web.elonn.local's clearResults() does the same: `panel.collapsed =
    // false`).
    var resultsPaneChangedCount by remember { mutableStateOf(0) }

    suspend fun loadLoginForm() {
        try {
            val dataset = auth.loadForm("login")
            val action = findLoginAction(dataset)
            screen = if (action != null) Screen.Login(action) else Screen.Failed("No login action in auth-form Dataset.")
        } catch (e: Exception) {
            screen = Screen.Failed(e.message ?: "Could not reach api.elonn.")
        }
    }

    suspend fun performCall(currentToken: String, datasetId: String?, threadId: String?, request: WorldCallRequest) {
        isBusy = true
        try {
            // Attached here, not per call site -- mirrors unity.elonn.app's ElonnRuntimeApp
            // .PerformCall exactly, which sets request.Origin/RadiusMeters on every call
            // whenever a location is available, not just ones that look like a "nearby" search.
            // This Runtime never did this at all (confirmed live: a real "coffee shops nearby"
            // search came back with a Dataset-level status error, World having no origin to
            // search from, even though the device's own GPS fix was available the whole time).
            val effectiveRequest =
                currentLocation?.let {
                    request.copy(latitude = it.latitude, longitude = it.longitude, radiusMeters = DefaultRadiusMeters)
                } ?: request
            val dataset = world.call(currentToken, datasetId, threadId, effectiveRequest)
            val state = RuntimeInterpreter.apply(dataset)
            CurrentTheme.value = state.theme
            screen = Screen.Space(state)
        } catch (e: WorldAuthRequiredException) {
            tokenStore.clear()
            token = null
            loadLoginForm()
        } catch (e: Exception) {
            screen = Screen.Failed(e.message ?: "World request failed.")
        } finally {
            isBusy = false
        }
    }

    suspend fun restoreSpace(currentToken: String) {
        performCall(currentToken, datasetId = null, threadId = null, WorldCallRequest(operation = "world.restore"))
    }

    LaunchedEffect(Unit) {
        val stored = tokenStore.load()
        if (stored != null) {
            token = stored
            restoreSpace(stored)
        } else {
            loadLoginForm()
        }
    }

    suspend fun logout() {
        val previousToken = token
        tokenStore.clear()
        token = null
        if (!previousToken.isNullOrBlank()) {
            try {
                auth.logout(previousToken)
            } catch (e: Exception) {
                // Local logout must still complete if the API is temporarily unavailable.
            }
        }
        loadLoginForm()
    }

    when (val current = screen) {
        is Screen.Loading -> LoadingView()
        // xreal.elonn.app's PhoneRenderer.RenderStatus: Refresh is the retry
        // action on this transient failure state, not permanent chrome --
        // "a small floating card... not a screen-spanning block."
        is Screen.Failed -> ErrorView(current.message) {
            scope.launch {
                val currentToken = token
                if (currentToken != null) restoreSpace(currentToken) else loadLoginForm()
            }
        }
        is Screen.Login -> LoginView(current.action, current.error) { values ->
            scope.launch {
                screen = Screen.Loading
                try {
                    val invocation = current.action.getJSONObject("content").getJSONObject("operation_invocation")
                    val path = invocation.getJSONObject("submit").getString("path")
                    val result = auth.submit(path, values)
                    val accessToken = result.optJSONObject("context")?.optString("access_token").orEmpty()
                    if (accessToken.isNotBlank()) {
                        tokenStore.store(accessToken)
                        token = accessToken
                        restoreSpace(accessToken)
                    } else {
                        val retryAction = findLoginAction(result)
                        screen = if (retryAction != null) {
                            Screen.Login(retryAction, firstError(result))
                        } else {
                            Screen.Login(current.action, "Login failed.")
                        }
                    }
                } catch (e: Exception) {
                    screen = Screen.Login(current.action, e.message ?: "Login failed.")
                }
            }
        }
        is Screen.Space -> {
            // Any newly-carried Object with its own content.narration gets spoken once, the
            // moment it appears -- covers both an explicit open and a Next/Back Action bringing
            // a new Object into Carry, since both just produce a fresh RuntimeState the same way.
            // A container whose in-place step replaced its subject (Composer::navigatedSubject)
            // never changes its OWN id or content, so what's actually displayed -- and narrated
            // -- is its current subject when one is set, exactly as CarryObjectBodyContent
            // resolves it, not the container's own unchanging content.
            LaunchedEffect(current.state.datasetId) {
                val effectiveIds = current.state.carry.objectIds.map { id ->
                    current.state.objectsById[id]?.state?.subject.orEmpty().ifBlank { id }
                }
                val narratedId = effectiveIds.firstOrNull { id ->
                    id != lastNarratedObjectId && current.state.objectsById[id]?.content?.optJSONObject("narration") != null
                }
                if (narratedId != null) {
                    val narration = current.state.objectsById[narratedId]!!.content.getJSONObject("narration")
                    // World (Composer::withSpokenNarration()) already finishes this text for
                    // speech -- speech_text is the same text with its one known TTS-pronunciation
                    // fix already applied; text itself (also what's shown on screen) is used only
                    // when a Service's narration predates that field.
                    val spokenText = narration.optString("speech_text").ifBlank { narration.optString("text") }
                    narrator.speak(spokenText, narration.optString("language").ifBlank { "en-US" })
                    lastNarratedObjectId = narratedId
                }
            }
            // A content.body node's own behavior.speech, same effectiveIds resolution as the
            // narration effect above -- separate pass since more than one node across more
            // than one object may request speech at once, unlike narration's single slot.
            LaunchedEffect(current.state.datasetId) {
                val effectiveIds = current.state.carry.objectIds.map { id ->
                    current.state.objectsById[id]?.state?.subject.orEmpty().ifBlank { id }
                }
                effectiveIds.forEach { id ->
                    val obj = current.state.objectsById[id] ?: return@forEach
                    speechRequestedNodes(obj).forEach { node ->
                        val text = node.optString("text")
                        val key = "$id#speech#$text"
                        if (spokenBehaviorKeys.add(key)) {
                            narrator.speak(text, "en-US")
                        }
                    }
                }
            }
            SpaceView(
            state = current.state,
            isBusy = isBusy,
            resultsPaneChangedCount = resultsPaneChangedCount,
            onSelect = { objectId, originObjectId ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    // An Object with its own open Action (one whose real content needs a
                    // Service call the first time -- a message thread, a document, ...) must
                    // dispatch that Action, not world.focus: world.focus only re-presents data
                    // already in the current snapshot (world.elonn's Composer::focus() makes no
                    // Service call and hardcodes members = []), so focusing such an Object opens
                    // it with none of its real content, until its own open Action is dispatched
                    // separately. Mirrors web.elonn.local's openActionForObject()/openObject().
                    val open = openActionForObject(objectId, current.state)
                    val request = if (open != null) {
                        WorldCallRequest(
                            operation = "world.compose",
                            inputText = open.label,
                            operationInvocation = open.operationInvocation,
                            // Tapped from inside an already-open Carry Object (originObjectId
                            // non-empty): mirrors web.elonn.local's web-runtime.js
                            // originObjectFor()/opts.originObject -- world.elonn's
                            // Composer::compose() reads runtime_state.origin_object off ANY
                            // incoming call and, when it names an Object that is already
                            // carry-placed and tracked, navigates it in place
                            // (Composer::navigateInPlace()) instead of composing a fresh Carry
                            // Object. Tapped from a bare Results-pane Finding or a Space marker,
                            // originObjectId is "" and this stays null, same as before.
                            originObject = originObjectId.ifBlank { null },
                        )
                    } else if (originObjectId.isNotBlank()) {
                        // No open Action, but tapped from inside an already-open Carry Object
                        // (a message, a video already listed as that Object's own member): focus
                        // it in place (world.elonn's Composer::focusMember(), dev.elonn
                        // canonical/context.md "Recognized detail: member focus") instead of
                        // world.focus, which has no enclosing-container concept at all and would
                        // unconditionally mint a second, disconnected Carry Object for it.
                        WorldCallRequest(
                            operation = "world.focus_member",
                            inputText = "world.focus_member",
                            originObject = originObjectId,
                            member = objectId,
                        )
                    } else {
                        WorldCallRequest(
                            operation = "world.focus",
                            inputText = "world.focus",
                            originObject = objectId,
                            selectedObjectId = objectId,
                        )
                    }
                    performCall(currentToken, current.state.datasetId, current.state.threadId, request)
                }
            },
            onDispatch = { label, operationInvocation, originObjectId ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        current.state.threadId,
                        WorldCallRequest(
                            operation = "world.compose",
                            inputText = label,
                            operationInvocation = operationInvocation,
                            // Same in-place-navigation threading as onSelect above, for an
                            // explicit Action button (Reply, RSVP, a dashboard entrance, ...)
                            // fired from inside an already-open Carry Object.
                            originObject = originObjectId.ifBlank { null },
                        ),
                    )
                }
            },
            onClose = { objectId ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        current.state.threadId,
                        WorldCallRequest(operation = "world.close", inputText = "world.close", originObject = objectId),
                    )
                }
            },
            onBack = { objectId ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        current.state.threadId,
                        WorldCallRequest(operation = "world.back", inputText = "world.back", originObject = objectId),
                    )
                }
            },
            onFocusRegion = { objectId, region ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        current.state.threadId,
                        WorldCallRequest(operation = "world.focus_region", inputText = "world.focus_region", originObject = objectId, region = region),
                    )
                }
            },
            onSubmitFind = { query ->
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    // No current.state.threadId here (real bug, root-caused and fixed the same
                    // way in web.elonn.local's submitQuery(): opening a Discovery thread set a
                    // "current" thread id that every later, unrelated Entry search then silently
                    // kept continuing, with no way to tell). Omitting thread_id always starts a
                    // fresh, independent Thread.
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        threadId = null,
                        WorldCallRequest(operation = "world.compose", inputText = query),
                    )
                    resultsPaneChangedCount++
                }
            },
            onClearResults = {
                val currentToken = token ?: return@SpaceView
                scope.launch {
                    performCall(
                        currentToken,
                        current.state.datasetId,
                        current.state.threadId,
                        WorldCallRequest(operation = "world.clear", inputText = "world.clear"),
                    )
                    resultsPaneChangedCount++
                }
            },
            )
        }
    }
}

private fun findLoginAction(dataset: JSONObject): JSONObject? {
    val actions = dataset.optJSONArray("actions") ?: return null
    for (i in 0 until actions.length()) {
        val action = actions.getJSONObject(i)
        val invocation = action.optJSONObject("content")?.optJSONObject("operation_invocation")
        if (invocation?.optString("operation") == "identity.login") return action
    }
    return null
}

private fun firstError(result: JSONObject): String? {
    val objects = result.optJSONArray("objects") ?: return null
    for (i in 0 until objects.length()) {
        val error = objects.getJSONObject(i).optJSONObject("content")?.optString("error")
        if (!error.isNullOrBlank()) return error
    }
    return null
}

@Composable
private fun LoadingView() {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorView(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Elonn", style = MaterialTheme.typography.headlineMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) { Text("Refresh") }
    }
}

@Composable
private fun LoginView(action: JSONObject, error: String?, onSubmit: (JSONObject) -> Unit) {
    val invocation = action.getJSONObject("content").getJSONObject("operation_invocation")
    val arguments = invocation.getJSONObject("arguments")
    val keys = arguments.keys().asSequence().toList()
    val fieldValues = remember(action) { keys.associateWith { mutableStateOf("") } }
    val label = action.getJSONObject("content").optString("label").ifBlank { "Log in" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Elonn", style = MaterialTheme.typography.headlineMedium)
        Text("Native Android XR runtime spike", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.padding(top = 16.dp))

        for (key in keys) {
            val spec = arguments.getJSONObject(key)
            val fieldLabel = spec.optString("label", key)
            val isPassword = spec.optString("type") == "password"
            var value by fieldValues.getValue(key)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(fieldLabel) },
                singleLine = true,
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = if (isPassword) {
                    KeyboardOptions(keyboardType = KeyboardType.Password)
                } else {
                    KeyboardOptions.Default
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }

        if (!error.isNullOrBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }

        Button(
            onClick = {
                val payload = JSONObject()
                for (key in keys) payload.put(key, fieldValues.getValue(key).value)
                onSubmit(payload)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) {
            Text(label)
        }
    }
}

/**
 * A thin, faithful presentation of the World Dataset, per dev.elonn.local's
 * layout.md and terminology/window.md. Space is a real camera passthrough
 * background with markers placed by GPS bearing/distance plus live compass
 * heading (Geo.kt) -- unaffected by window mechanics, since Space Placement
 * is immutable and a marker's position is real-world geometry, not something
 * the member drags. Everything on Carry -- including Entry, which is Carry's
 * one non-closable window -- floats over that background as a window: move
 * (drag the header), resize (drag the corner), collapse (tap the header, or
 * an explicit control), close (all but Entry). No Object gets fewer
 * controls than another; Entry's only difference is `closable = false`.
 * Entry and the Results pane are one window, not two elements: Entry is that
 * window's header, and collapsing it is exactly layout.md's Results pane
 * show/hide -- "only Entry remains visible" when collapsed.
 *
 * layout.md: "No other permanent interface elements are presented alongside
 * Entry." There is no app-level title bar, refresh button, or logout button
 * here -- those aren't canonical chrome. Refresh only exists as the retry
 * action on the Screen.Failed state (ErrorView), matching xreal.elonn.app's
 * PhoneRenderer.RenderStatus ("a small floating card... not chrome"). Log
 * out isn't Runtime chrome at all -- web.elonn.local's web-runtime.js: "Logout
 * rides on every member.profile object," an ordinary Action on that Object,
 * rendered generically like any other Action once that Object is open on
 * Carry -- not yet reachable here since this Runtime has no Dashboard/entry
 * point to open the member's own profile Object.
 */
@Composable
private fun SpaceView(
    state: RuntimeState,
    isBusy: Boolean,
    resultsPaneChangedCount: Int,
    onSelect: (String, String) -> Unit,
    onDispatch: (String, JSONObject, String) -> Unit,
    onClose: (String) -> Unit,
    onBack: (String) -> Unit,
    onSubmitFind: (String) -> Unit,
    onClearResults: () -> Unit,
    onFocusRegion: (String, String) -> Unit,
) {
    // A Space Placement names exactly one Object (placement.md: "A Placement positions one
    // Object, never a Collection") -- World never emits one naming a Collection, so there is no
    // Collection-expansion step here.
    val spaceObjects = state.space.objectIds.mapNotNull { state.objectsById[it] }
    // A Space marker is always a top-level selection, never inside an already-open Carry Object.
    val markerContent: @Composable (WorldObject, Double, Modifier) -> Unit = { obj, distanceMeters, markerModifier ->
        SpaceMarker(
            obj = obj,
            distanceMeters = distanceMeters,
            selected = obj.id == state.selectedObjectId,
            onSelect = { id -> onSelect(id, "") },
            modifier = markerModifier,
        )
    }

    val carry = CarryInputs(
        state = state,
        isBusy = isBusy,
        resultsPaneChangedCount = resultsPaneChangedCount,
        onSelect = onSelect,
        onDispatch = onDispatch,
        onClose = onClose,
        onBack = onBack,
        onSubmitFind = onSubmitFind,
        onClearResults = onClearResults,
        onFocusRegion = onFocusRegion,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Headset: starts in Home Space (see HeadsetSpaceView's own doc) -- Full Space, markers,
        // and Carry's Subspace/SpatialPanel hosting only exist once the member asks for them.
        // Phone: classic ARCore camera passthrough, with Carry inline (CarryLayer), unchanged.
        // Both render the same markers through markerContent; Carry's actual window/header/body
        // content is shared between every hosting (CarryLayer/FloatingWindow for phone and Home
        // Space, SpatialCarryLayer/SpatialFloatingWindow for Full Space), only hosting differs.
        if (usesSpatialSpacePresentation(LocalContext.current)) {
            HeadsetSpaceView(spaceObjects = spaceObjects, markerContent = markerContent, carry = carry)
        } else {
            ClassicArCoreSpace(
                spaceObjects = spaceObjects,
                modifier = Modifier.fillMaxSize(),
                markerContent = markerContent,
            )
            CarryLayer(carry)
        }
    }
}

/**
 * The headset Runtime's own split, decided here rather than in ArCorePassthrough.kt or
 * SpatialCarryLayer: Home Space by default (manifest), where Entry/Findings render as an
 * ordinary flat window -- [CarryLayer], the exact same composable the phone uses -- genuinely
 * coexisting with whatever else the member is running, with real native system chrome
 * (Follow/expand/minimize/close) that this app does not draw itself (confirmed live: a Chrome
 * window gets the identical toolbar). Full Space, the only mode Space markers (real-world-
 * anchored SceneCore content) can render in at all (confirmed live: entity creation succeeds
 * with zero errors in Home Space, but nothing appears, until Full Space is requested), is
 * entered only when the member asks to see them -- `session.scene.requestFullSpace()`/
 * `requestHomeSpace()`, the same member-triggered transition Google's own `SpaceToggleButton`
 * pattern uses. This is additive, not a swap: Entry/Findings/opened Carry Object windows keep
 * working once in Full Space too (via [SpatialCarryLayer]); Entry just stops head-locking there,
 * since Home Space already covers "always present" (see [SpatialCarryLayer]'s own doc).
 *
 * The Home/Full Space switch itself is wired into Entry's own header (see [SpaceToggle]'s doc) --
 * not a floating overlay on the Activity's own default 2D panel, which was tried first and
 * confirmed live as a real mistake: Home Space renders that panel as a bounded, findable window,
 * but Full Space gives it no comparable obvious position at all, so the member could not find
 * their way back ("The 'show nearby' button was in the corner of the app window. We are not in
 * an app window now."). Entry's header is the one thing guaranteed to exist and be visible in
 * both spaces, so the switch lives there instead.
 *
 * Camera/location/scene-understanding/head-tracking permissions are requested only at the
 * moment the member actually asks for Full Space, not before -- nothing about Entry/Findings in
 * Home Space needs them.
 */
@Composable
private fun HeadsetSpaceView(
    spaceObjects: List<WorldObject>,
    markerContent: @Composable (WorldObject, Double, Modifier) -> Unit,
    carry: CarryInputs,
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var session by remember { mutableStateOf<Session?>(null) }
    var inFullSpace by remember { mutableStateOf(false) }
    var requestingFullSpace by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(hasSpacePermissions(context)) }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { _ -> permissionGranted = hasSpacePermissions(context) }
    val requiredPermissions =
        arrayOf(
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            "android.permission.SCENE_UNDERSTANDING_COARSE",
            "android.permission.HEAD_TRACKING",
        )

    // Creating this Session is itself what puts Android XR's window manager into
    // full-space-managed desktop mode -- confirmed live: the Task's own xrDesktopMode flips to
    // full-space-managed the instant a Session exists, even while this composable's own
    // inFullSpace is still false, unlike an ordinary app's Task (xrDesktopMode=home-space).
    // Creating the session eagerly on launch (the previous code, LaunchedEffect(Unit) right when
    // this composable entered composition) left Home Space's flat Entry window with no real 2D
    // surface to draw on at the system level, regardless of what this Compose tree itself
    // rendered -- confirmed live: launch showed Space markers with no Entry and no Nearby
    // control at all, every time. Deferring session creation until the member actually requests
    // Full Space (this LaunchedEffect only runs once requestingFullSpace is set from the toggle
    // below) is what keeps Home Space's own launch genuinely flat.
    LaunchedEffect(requestingFullSpace) {
        if (!requestingFullSpace) return@LaunchedEffect
        val created = session ?: createXrSession(activity)
        session = created
        if (created != null) {
            created.scene.requestFullSpace()
            inFullSpace = true
        }
        requestingFullSpace = false
    }

    val currentSession = session
    Box(modifier = Modifier.fillMaxSize()) {
        val spaceToggle =
            SpaceToggle(
                label = when {
                    inFullSpace -> "Exit nearby"
                    requestingFullSpace -> "Starting..."
                    !permissionGranted -> "Grant access"
                    else -> "Nearby"
                },
                onToggle = {
                    when {
                        inFullSpace -> {
                            currentSession?.scene?.requestHomeSpace()
                            inFullSpace = false
                        }
                        !permissionGranted -> permissionLauncher.launch(requiredPermissions)
                        else -> requestingFullSpace = true
                    }
                },
            )

        if (inFullSpace && currentSession != null) {
            ArCoreSpace(
                session = currentSession,
                spaceObjects = spaceObjects,
                modifier = Modifier.fillMaxSize(),
                markerContent = markerContent,
                carry = carry,
                carryContent = { SpatialCarryLayer(it, spaceToggle) },
            )
        } else {
            CarryLayer(carry, spaceToggle)
        }
    }
}

/**
 * Any carried Object's own content.suggested_prompt.text, for Entry's placeholder -- a general
 * Runtime primitive (the same category as Narrator's content.narration), not something keyed to
 * any one Service. Null when nothing currently carried declares one, so Entry falls back to its
 * own ordinary placeholder.
 */
private fun carrySuggestedPrompt(carryObjects: List<WorldObject>): String? =
    carryObjects.firstNotNullOfOrNull { obj ->
        obj.content.optJSONObject("suggested_prompt")?.optString("text")?.takeIf { it.isNotBlank() }
    }

/**
 * Everything the Carry layer renders, passed as one value. The headset hosts Carry in a separate
 * panel, so its content must observe these inputs as they change rather than capture a snapshot.
 */
internal data class CarryInputs(
    val state: RuntimeState,
    val isBusy: Boolean,
    val resultsPaneChangedCount: Int,
    // (objectId, originObjectId) -- originObjectId is the already-open Carry Object this
    // selection happened inside, or "" from a bare Results-pane Finding/Space marker. See
    // CarryObjectBodyContent, which is the one place that binds it to a non-empty obj.id.
    val onSelect: (String, String) -> Unit,
    // (label, operationInvocation, originObjectId) -- same originObjectId meaning as onSelect.
    val onDispatch: (String, JSONObject, String) -> Unit,
    val onClose: (String) -> Unit,
    val onBack: (String) -> Unit,
    val onSubmitFind: (String) -> Unit,
    val onClearResults: () -> Unit,
    val onFocusRegion: (String, String) -> Unit,
)

/**
 * The Home/Full Space switch, wired into Entry's own header next to Clear and Hide -- not a
 * floating overlay on the Activity's own default 2D panel, confirmed live as genuinely
 * unreachable: Home Space renders that panel as a bounded, findable window, but Full Space gives
 * it no comparable obvious position at all (same category of problem as every other "treat
 * headset chrome like it's an ordinary screen" mistake this session already undid). Only ever
 * non-null on the headset (HeadsetSpaceView owns the actual session.scene.request*Space() calls
 * and permission gating); phone's CarryLayer call site always omits it.
 */
internal data class SpaceToggle(val label: String, val onToggle: () -> Unit)

/**
 * The Carry layer: Entry with its Results pane, and every Carry window. Presentation-agnostic:
 * the headset hosts it in a head-locked panel, the phone shows it inline.
 */
@Composable
internal fun CarryLayer(inputs: CarryInputs, spaceToggle: SpaceToggle? = null) {
    val state = inputs.state
    val context = LocalContext.current
    val panelStore = remember { PanelStore(context) }
    // Camera background is full-bleed, behind the status/navigation bars
    // (edge-to-edge, per MainActivity's setDecorFitsSystemWindows(false));
    // windows measure/clamp against the safe-drawing area instead, one inset
    // in from that, so Entry/Carry windows never default or drag under a
    // system bar. Two different bounds, deliberately.
    var boundsPx by remember { mutableStateOf(IntSize.Zero) }

    val carryObjects = state.carry.objectIds.mapNotNull { state.objectsById[it] }

    // Entry and every Carry window live in the safe-drawing area, not
    // the true full-screen bounds above -- otherwise a window's default
    // position, or a drag/resize clamp, could land it under the status
    // or navigation bar where it's unreachable.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .onSizeChanged { boundsPx = it },
    ) {
        if (boundsPx != IntSize.Zero) {
            EntryResultsWindow(
                panelStore = panelStore,
                boundsPx = boundsPx,
                findings = state.findings,
                state = state,
                isBusy = inputs.isBusy,
                resultsPaneChangedCount = inputs.resultsPaneChangedCount,
                // A Results-pane Finding is never inside an already-open Carry Object.
                onSelect = { id -> inputs.onSelect(id, "") },
                onSubmitFind = inputs.onSubmitFind,
                onClearResults = inputs.onClearResults,
                spaceToggle = spaceToggle,
            )

            carryObjects.forEachIndexed { index, obj ->
                key(obj.id) {
                    CarryObjectWindow(
                        obj = obj,
                        index = index,
                        panelStore = panelStore,
                        boundsPx = boundsPx,
                        state = state,
                        inputs = inputs,
                    )
                }
            }
        }
    }
}

/**
 * One opened Carry Object's title, as FloatingWindow's/SpatialWindowHeader's `header` slot wants
 * it (ignoring collapsed/toggleCollapsed -- this title never changes shape when collapsed). Tiny,
 * but still shared rather than written twice: the phone's inline [CarryLayer] and the headset's
 * [SpatialCarryLayer] both show exactly this.
 */
@Composable
private fun RowScope.CarryObjectHeaderTitle(obj: WorldObject) {
    Text(
        obj.title,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
}

/**
 * One opened Carry Object's body (document regions, or summary/body/resources/members/actions).
 * Shared between the phone's inline [CarryLayer] (hand-rolled drag/resize via [FloatingWindow])
 * and the headset's [SpatialCarryLayer] (its own SpatialPanel, native move/resize) -- only the
 * hosting differs, never this content.
 */
@Composable
private fun CarryObjectBodyContent(
    obj: WorldObject,
    state: RuntimeState,
    inputs: CarryInputs,
    // Phone's FloatingWindow gives this a fixed-height parent, so fillMaxHeight() here means
    // "fill that." The headset's SpatialFloatingWindow has no fixed height at all (see its own
    // doc for why) -- an unbounded parent, where fillMaxHeight() is invalid, so SpatialCarryLayer
    // passes an explicit height instead.
    modifier: Modifier = Modifier.fillMaxHeight(),
) {
    // dev.elonn canonical/context.md, "Recognized detail: member focus": a container whose
    // entry.subject is set is currently navigated into that one member (world.focus_member) --
    // show that member's own content in place of the member list, exactly as a focused document
    // region replaces the region list, with the SAME Back control (hasHistory) returning to it.
    val subjectId = obj.state?.subject.orEmpty()
    val subjectObj = subjectId.takeIf { it.isNotBlank() }?.let { state.objectsById[it] }

    // This window's own scrolling (FloatingWindow's body
    // doc): plain stacked content, so verticalScroll, not a
    // list -- e.g. the account Dashboard's stack of forms is
    // taller than the window's fixed height.
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
    ) {
        // Whichever Object is actually on screen -- the focused subject, or the container
        // itself before anything is focused. Its own `body` already carries its Actions
        // wherever World and the Service placed them (dev.elonn canonical/object.md, Content
        // body; Actions not placed in body) -- SingleObjectBody renders the whole thing in that
        // one given order, so there is nothing left here to decide.
        val displayObj = subjectObj ?: obj
        SingleObjectBody(displayObj = displayObj, containerObj = obj, state = state, inputs = inputs)
        if (subjectObj == null) {
            // A member row rendered inside this already-open Carry Object navigates it in
            // place (originObjectId = obj.id) rather than opening a new one -- see
            // CarryInputs.onSelect's own doc. Collection membership has its own order
            // (dataset.md, Ordering) independent of body; it is not a body node.
            MemberContent(obj, state, onSelect = { id -> inputs.onSelect(id, obj.id) })
        }
    }
}

/**
 * The content of a single Object, opened directly or currently focused as a container's
 * subject -- document regions, or summary/body/media/resources. `displayObj` is whose content
 * to show; `containerObj` is whose navigation entry (region, history/Back) governs it -- the
 * same Object when opened directly, but different once `displayObj` is a focused subject
 * (see CarryObjectBodyContent, above). Splitting these out is what lets a focused subject reuse
 * this exact rendering instead of duplicating it.
 */
@Composable
private fun SingleObjectBody(displayObj: WorldObject, containerObj: WorldObject, state: RuntimeState, inputs: CarryInputs) {
    // A member row or Action button rendered inside this already-open Carry Object navigates
    // it in place (originObjectId = containerObj.id) rather than opening a new one -- see
    // CarryInputs.onDispatch's own doc.
    val dispatch: (String, JSONObject) -> Unit = { label, invocation -> inputs.onDispatch(label, invocation, containerObj.id) }
    if (displayObj.type == "document") {
        // An interpreted web document (Find's find.open result,
        // dev.elonn canonical/html.md) is partitioned into semantic
        // regions (content.regions), never content.body -- mirrors
        // web.elonn.local's documentNode()/unity.elonn.app's
        // RenderDocument() exactly, including presenting the region
        // list first and never falling back to summary/body for a
        // document (a region IS its content, not a substitute for
        // it).
        DocumentBody(
            obj = displayObj,
            focusedRegion = containerObj.state?.region.orEmpty(),
            // Region focus always scopes to the CONTAINER's own navigation entry, not
            // whichever object's regions happen to be on screen (DocumentBody's own id
            // argument matches containerObj.id when displayObj === containerObj, but
            // discarded and replaced here so a focused subject's regions still land on the
            // container's history).
            onFocusRegion = { _, region -> inputs.onFocusRegion(containerObj.id, region) },
            state = state,
            dispatch = dispatch,
        )
    } else {
        // summary and body are not a strict either/or (object.md,
        // Content body: the canonical text fields "remain
        // separate, top-level, and unaffected by body").
        // decision.summary_is_descriptive_not_a_content_excerpt_
        // 20261024: summary is an optional descriptive field,
        // never a derived content excerpt -- a legitimate summary
        // and a real body may coexist, and this screen never
        // suppresses either based solely on the presence of the
        // other, even when body carries its own real text.
        if (displayObj.summary.isNotBlank()) {
            Text(displayObj.summary, style = MaterialTheme.typography.bodyMedium)
        }
        if (displayObj.type == "video" || displayObj.type == "audio") {
            // A promoted media Object's own content.body thumbnail-image media node is a
            // fallback for when nothing else is playable -- MediaObjectBody already shows it
            // only in that case, so it must not also go through the generic BodyContentNodes
            // path here (that produced the thumbnail and the real embed stacked together).
            MediaObjectBody(displayObj, state)
        } else {
            val bodyNodes = displayObj.content.optJSONArray("body")
            if (bodyNodes != null && bodyNodes.length() > 0) {
                BodyContentNodes(bodyNodes, state, dispatch)
            }
            ResourceLines(displayObj, state)
        }
    }
}

/** One opened Carry Object's window on the phone: [FloatingWindow] combines header and body. */
@Composable
private fun CarryObjectWindow(
    obj: WorldObject,
    index: Int,
    panelStore: PanelStore,
    boundsPx: IntSize,
    state: RuntimeState,
    inputs: CarryInputs,
) {
    FloatingWindow(
        panelId = obj.id,
        store = panelStore,
        boundsPx = boundsPx,
        defaultX = 24.dp + (index * 18).dp,
        defaultY = 320.dp + (index * 18).dp,
        defaultWidth = 300.dp,
        defaultHeight = 220.dp,
        closable = true,
        onClosed = { inputs.onClose(obj.id) },
        canGoBack = obj.state?.hasHistory == true,
        onBack = { inputs.onBack(obj.id) },
        objectContent = state.objectContent,
        header = { _, _ -> CarryObjectHeaderTitle(obj) },
        body = { CarryObjectBodyContent(obj, state, inputs) },
    )
}

/**
 * Carry while Full Space is active (SpaceView decides when that is -- Full Space is now
 * member-requested, not automatic on launch; see SpaceView's own doc), built from real
 * Compose-for-XR Subspace/SpatialPanel entities instead of one PanelEntity hand-rolled with a
 * per-frame setPose loop (ArCorePassthrough.kt's old ArCoreSpace carry-hosting code, removed).
 * That approach fought the platform on several fronts, each confirmed live on a real XREAL Aura,
 * each corrected by matching how web.elonn.local already solves the identical problem rather than
 * inventing a new model:
 * 1. Its one oversized shared canvas (2.4x1.35m) made Entry's content sit outside the visible
 *    render area even though the hosting panel itself was centered correctly.
 * 2. One window is ONE SpatialPanel, not two. Two earlier wrong turns here: (a) a single panel
 *    whose declared height toggled between two fixed values on collapse recentered around its
 *    own pose, visibly relocating the header every time "Hide" was pressed; (b) splitting header
 *    and body into two independently [movable]/[resizable] Entities fixed that, but broke moving
 *    the window at all -- confirmed live, "neither the header or the body drag." web.elonn.local
 *    (web-renderer.js's floatingPanel/updateFloatingPanelChrome) already has the real answer: one
 *    draggable/resizable element per window, header and body as plain children inside it, and
 *    collapsing clears the explicit height entirely (not a second fixed value) so the element
 *    naturally shrinks to its own header's measured size. [SpatialFloatingWindow] is that, ported
 *    to Compose for XR: the hosting [SpatialPanel] below never declares a `.height()` at all, so
 *    there is never a size TRANSITION to recenter around, collapsed or not -- its own doc has the
 *    full story.
 * 3. Entry doesn't head-lock here either, even though it briefly did (`Subspace(follow =
 *    FollowTarget.ArDevice(...))`, since removed): that was built to make Entry an
 *    always-present companion, which is now Home Space's job (SpaceView). Once the member is
 *    already in Full Space asking to see markers, Entry is just another ordinary Carry window --
 *    movable/resizable like any opened Object, placed once and left where the member puts it.
 *
 * Every Carry window -- Entry included -- gets its own independent [Subspace]: a Subspace never
 * inherits another's position, orientation, or scale, which is exactly right here, since none of
 * these windows are meant to move together.
 */
@Composable
internal fun SpatialCarryLayer(inputs: CarryInputs, spaceToggle: SpaceToggle? = null) {
    val state = inputs.state
    val context = LocalContext.current
    val panelStore = remember { PanelStore(context) }
    val carryObjects = state.carry.objectIds.mapNotNull { state.objectsById[it] }

    // Hoisted here, not inside EntryHeaderContent/EntryBodyContent: Clear (header) and the
    // search field (body) must agree on the same query even though they're composed from two
    // different call sites (this one and the phone's EntryResultsWindow).
    var query by remember { mutableStateOf("") }

    Subspace {
        SpatialPanel(
            // No .height() -- see this function's own doc and SpatialFloatingWindow's for why.
            modifier = SubspaceModifier.width(EntryWidth).movable().resizable(),
        ) {
            SpatialFloatingWindow(
                panelId = "entry",
                store = panelStore,
                closable = false,
                // A completed search should never sit hidden behind an already-collapsed pane --
                // expand every time a world.compose search finishes (success or failure; a
                // failure still has a status message worth surfacing).
                expandOnChangeOf = if (inputs.resultsPaneChangedCount > 0) inputs.resultsPaneChangedCount else null,
                header = { collapsed, toggleCollapsed ->
                    EntryHeaderContent(state, state.findings, collapsed, toggleCollapsed, query, { query = it }, inputs.onClearResults, spaceToggle)
                },
                body = {
                    EntryBodyContent(
                        state, state.findings, inputs.isBusy, query, { query = it },
                        // A Results-pane Finding is never inside an already-open Carry Object.
                        { id -> inputs.onSelect(id, "") },
                        inputs.onSubmitFind,
                        listModifier = Modifier.height(EntryFindingsListHeight).fillMaxWidth(),
                        suggestedPrompt = carrySuggestedPrompt(carryObjects),
                    )
                },
            )
        }
    }

    carryObjects.forEachIndexed { index, obj ->
        key(obj.id) {
            // A beat never names a specific Object as its own interaction/position target --
            // layout always uses the plain index-based stagger.
            val (offsetX, offsetZ) = (index * 40).dp to (index * 40).dp
            Subspace(
                // +Z is toward the viewer (ArCorePassthrough.kt/ClassicArSpace.kt: -Z is forward/
                // away), so each later-opened window must get an increasing POSITIVE z to land in
                // front of earlier ones, not behind them.
                modifier = SubspaceModifier.offset(x = offsetX, z = offsetZ),
            ) {
                SpatialPanel(
                    modifier = SubspaceModifier.width(ObjectWidth).movable().resizable(),
                ) {
                    SpatialFloatingWindow(
                        panelId = obj.id,
                        store = panelStore,
                        closable = true,
                        onClosed = { inputs.onClose(obj.id) },
                        canGoBack = obj.state?.hasHistory == true,
                        onBack = { inputs.onBack(obj.id) },
                        objectContent = state.objectContent,
                        header = { _, _ -> CarryObjectHeaderTitle(obj) },
                        body = { CarryObjectBodyContent(obj, state, inputs, modifier = Modifier.height(ObjectBodyContentHeight)) },
                    )
                }
            }
        }
    }
}

private val EntryWidth = 420.dp
private val EntryFindingsListHeight = 320.dp
private val ObjectWidth = 360.dp
private val ObjectBodyContentHeight = 240.dp

/**
 * Entry and the Results pane as one window (layout.md, terminology/window.md).
 * The header/topbar carries only the title, Clear, and show/hide -- Entry
 * itself (form field, submit; microphone omitted, this Runtime has no voice
 * input yet) sits at the bottom of the body, chat-input style, below the
 * Results pane (Findings), matching web.elonn.local's Entry-at-bottom change
 * (2026-10-14) -- a fresh result lands next to Entry at the end of the list,
 * not up top out of view. `closable = false`: this window must always exist.
 * Submitting dispatches world.compose with the typed text as Call content
 * (xreal.elonn.app's ElonnRuntimeApp.SubmitFind uses the same contract).
 * Clear dispatches world.clear, which empties the Results pane in World's
 * saved state, not just this screen. Collapsing (tap the header, or the
 * explicit show/hide button) is local-only and never touches World -- exactly
 * layout.md's "does not hide Entry, no effect on Carry or Space."
 */
@Composable
private fun EntryResultsWindow(
    panelStore: PanelStore,
    boundsPx: IntSize,
    findings: List<FindingEntry>,
    state: RuntimeState,
    isBusy: Boolean,
    resultsPaneChangedCount: Int,
    onSelect: (String) -> Unit,
    onSubmitFind: (String) -> Unit,
    onClearResults: () -> Unit,
    spaceToggle: SpaceToggle? = null,
) {
    var query by remember { mutableStateOf("") }
    val carryObjects = state.carry.objectIds.mapNotNull { state.objectsById[it] }

    FloatingWindow(
        panelId = "entry",
        store = panelStore,
        boundsPx = boundsPx,
        defaultX = 16.dp,
        defaultY = 88.dp,
        defaultWidth = 340.dp,
        defaultHeight = 340.dp,
        closable = false,
        // A completed search should never sit hidden behind an already-collapsed pane -- expand
        // every time a world.compose search finishes (success or failure; a failure still has a
        // status message worth surfacing), never on some other unrelated recomposition.
        expandOnChangeOf = if (resultsPaneChangedCount > 0) resultsPaneChangedCount else null,
        header = { collapsed, toggleCollapsed ->
            EntryHeaderContent(state, findings, collapsed, toggleCollapsed, query, { query = it }, onClearResults, spaceToggle)
        },
        body = {
            EntryBodyContent(
                state, findings, isBusy, query, { query = it }, onSelect, onSubmitFind,
                suggestedPrompt = carrySuggestedPrompt(carryObjects),
            )
        },
    )
}

/**
 * Entry's header row content, shared between the phone's [EntryResultsWindow] (one combined
 * [FloatingWindow]) and the headset's [SpatialCarryLayer] (its own [SpatialFloatingWindow]).
 * `query`/`onQueryChange` are hoisted to whichever caller owns them, since Clear (here) and the
 * search field (in [EntryBodyContent]) must agree on the same value even when header and body are
 * composed from two different call sites. `spaceToggle` is [SpaceToggle]'s own doc: wired in here,
 * next to Clear/Hide, not as a separate floating control -- confirmed live as the only place on
 * the headset that is reliably findable in both Home and Full Space, since this header always
 * exists in both.
 */
@Composable
private fun RowScope.EntryHeaderContent(
    state: RuntimeState,
    findings: List<FindingEntry>,
    collapsed: Boolean,
    toggleCollapsed: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onClearResults: () -> Unit,
    spaceToggle: SpaceToggle? = null,
) {
    Text(state.findContent.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
    if (findings.isNotEmpty()) {
        // web.elonn.local's clearResults() resets the typed query alongside emptying the
        // Results pane (queryInput.value = '') -- this button, unlike Go
        // (constraint.androidxr_go_never_clears_query_20260927, which is specific to
        // submitting a search), is expected to clear the box.
        TextButton(onClick = {
            onQueryChange("")
            onClearResults()
        }) { Text(state.findContent.clearLabel) }
    }
    TextButton(onClick = toggleCollapsed) { Text(if (collapsed) "Show" else "Hide") }
    if (spaceToggle != null) {
        TextButton(onClick = spaceToggle.onToggle) { Text(spaceToggle.label) }
    }
}

/**
 * Entry's body content -- see [EntryHeaderContent]'s doc for why `query` is hoisted, not local,
 * and [CarryObjectBodyContent]'s doc for why `listModifier` defaults to `weight(1f)` (phone's
 * FloatingWindow has a fixed-height parent) but the headset passes an explicit height instead
 * (SpatialFloatingWindow has none).
 */
@Composable
private fun ColumnScope.EntryBodyContent(
    state: RuntimeState,
    findings: List<FindingEntry>,
    isBusy: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSelect: (String) -> Unit,
    onSubmitFind: (String) -> Unit,
    listModifier: Modifier = Modifier.weight(1f).fillMaxWidth(),
    // The current beat's own suggested_prompt (demo.elonn.local's presentation.sequence
    // Resource doc) -- a nudge shown as Entry's own placeholder, never text this Runtime
    // submits on the member's behalf. Null outside an active beat with one, or with no active
    // sequence at all, which is the ordinary case -- Entry's real default placeholder wins then.
    suggestedPrompt: String? = null,
) {
    // dataset.md: World resolves one status (severity + message) per
    // Dataset; the Runtime renders exactly that, not its own derived
    // error text. Shown here, in Entry's own window, rather than as
    // separate standalone chrome.
    if (state.status.severity != "ok" && state.status.message.isNotBlank()) {
        Text(
            state.status.message,
            color = if (state.status.severity == "error") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
    // The Results list takes whatever space is left above Entry, which
    // sits at the bottom of this window, chat-input style (matches
    // web.elonn.local's Entry-at-bottom change, record
    // next_step.androidxr_discovery_thread_rendering_plan_20261014c
    // step 2) -- a fresh result appends at the end, next to where Entry
    // already is, instead of up top out of view.
    Box(modifier = listModifier) {
        if (findings.isEmpty()) {
            Text("No results yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(ElonnSpacing.xs),
            ) {
                // dataset.findings interleaves collection- and object-kind entries, oldest
                // first (web.elonn.local's findingsView) -- rendering object-kind only, as
                // this once did, silently drops every collection result (e.g. Maps'
                // maps.reverse answer to a Discovery-thread query like "where am I").
                items(findings) { entry ->
                    when (entry.kind) {
                        "object" -> state.objectsById[entry.id]?.let { ObjectRow(it, state, onSelect) }
                        "collection" -> state.collectionsById[entry.id]?.let { CollectionFinding(it, state, onSelect) }
                    }
                }
            }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = ElonnSpacing.xs),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(suggestedPrompt ?: state.findContent.placeholder) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        if (isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp).padding(start = ElonnSpacing.xs), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = { if (query.isNotBlank()) onSubmitFind(query) }) { Text(state.findContent.searchLabel) }
        }
    }
}

/**
 * A Space marker card. Positioning is entirely the caller's concern now
 * (ArCorePassthrough.kt's ArCoreSpace passes a Modifier that places this at the
 * real ARCore-tracked screen position for this object's Anchor, recomputed
 * every frame from the camera's own view/projection matrices) -- this
 * composable only renders the card, it does not know or care where it ends
 * up on screen.
 */
@Composable
private fun SpaceMarker(
    obj: WorldObject,
    distanceMeters: Double,
    selected: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedColor = MaterialTheme.colorScheme.primaryContainer
    val unselectedColor = MaterialTheme.colorScheme.surface
    Column(
        modifier = modifier
            .background(if (selected) selectedColor else unselectedColor, RoundedCornerShape(ElonnRadius.card))
            .border(
                ElonnBorderWidth,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(ElonnRadius.card),
            )
            .clickable { onSelect(obj.id) }
            .padding(ElonnSpacing.xs),
    ) {
        // Space markers are read at a distance inside a headset, so they use body-scale type.
        if (obj.title.isNotBlank()) {
            Text(obj.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
        }
        Text("${distanceMeters.toInt()}m away", style = MaterialTheme.typography.bodyLarge, color = Color.White)
    }
}

/** resource.md: an external-reference Resource's own label, or its domain when it has none --
 * never prefixed ("Source: ..."); the reference reads on its own, the same text wherever a
 * Runtime shows it (the Results-pane row below, or ResourceLines' detail view). */
private fun externalReferenceText(resource: WorldResource): String =
    resource.label.ifBlank { domainOf(resource.source) }

/** The first external-reference Resource's text, for a compact single-line summary (e.g. a
 * Results-pane row) -- mirrors web.elonn.local's cardLinks(), which likewise shows only the
 * first Resource with a source, not every one. */
private fun firstExternalReferenceText(obj: WorldObject, state: RuntimeState): String? {
    for (resourceId in obj.resourceIds) {
        val resource = state.resourcesById[resourceId] ?: continue
        if (resource.isExternalReference) {
            return externalReferenceText(resource)
        }
    }
    return null
}

/**
 * An embed-kind Resource's own executable URL, realized the same way web.elonn.local's
 * embedFrame() and unity.elonn.app's ElonnEmbedActivity do: as an `<iframe>` inside a real
 * host document loaded via loadDataWithBaseURL, never by navigating the WebView itself
 * directly to the embed URL. Many embed players (including YouTube's) validate their own
 * embedding origin and reject a bare top-level navigation to the embed URL as an invalid
 * configuration -- not a provider-specific quirk, it is how the provider embed contract (an
 * iframe src, not a page to visit) is meant to be honored. elonn.com is a real https origin
 * this platform legitimately owns, matching what a real browser tab hosting the equivalent
 * web iframe would present. Keyed on the source itself so a changed embed gets a fresh WebView
 * rather than an in-place reload racing the new host document against the old one.
 */
@Composable
private fun EmbedWebView(source: String, modifier: Modifier) {
    key(source) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // A vetted embed Resource is, by definition, third-party content realized
                    // inside our own WebView surface -- WebView blocks third-party cookies by
                    // default (API 21+), which breaks any embedded player relying on them to
                    // initialize.
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    cookieManager.setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    val host = "<!DOCTYPE html><html><head><style>" +
                        "html,body{margin:0;padding:0;background:#000;height:100%;}" +
                        "iframe{position:fixed;top:0;left:0;width:100%;height:100%;border:0;}" +
                        "</style></head><body><iframe src=\"" + source +
                        "\" allow=\"autoplay; encrypted-media\" allowfullscreen></iframe></body></html>"
                    loadDataWithBaseURL("https://elonn.com/", host, "text/html", "utf-8", null)
                }
            },
        )
    }
}

/**
 * A promoted media Object (a `video`/`audio` Object from an interpreted document or an oEmbed
 * provider match, dev.elonn canonical/oembed.md) -- mirrors web.elonn.local's mediaObjectNode()
 * exactly: an embed-kind Resource realizes as the WebView surface, EXCLUSIVELY, never alongside
 * the Object's own content.body thumbnail-image media node. The thumbnail is only a fallback for
 * when no playable surface exists at all -- the two are not additive. Rendering this Object
 * through the generic body-nodes-then-resource-lines path (CarryObjectBodyContent's other branch)
 * showed both stacked in the same window, confirmed live as a real bug: the thumbnail and the
 * actual YouTube embed, one on top of the other, not a single clean player.
 */
@Composable
private fun MediaObjectBody(obj: WorldObject, state: RuntimeState) {
    val embedResource = firstEmbeddableResource(obj, state)
    if (embedResource != null) {
        EmbedWebView(
            source = embedResource.source,
            modifier = Modifier.fillMaxWidth().height(220.dp),
        )
        return
    }
    val thumbnail = firstImageMediaResource(obj, state)
    if (thumbnail != null) {
        RemoteImage(
            url = thumbnail.source,
            maxHeight = 220.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val link = obj.content.optString("source")
    if (link.isNotBlank()) {
        Text(
            domainOf(link),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun firstEmbeddableResource(obj: WorldObject, state: RuntimeState): WorldResource? {
    for (resourceId in obj.resourceIds) {
        val resource = state.resourcesById[resourceId] ?: continue
        if (resource.isEmbeddable) return resource
    }
    return null
}

/** resource.md: a real embed loads; anything else is reference text only, never opened. */
@Composable
private fun ResourceLines(obj: WorldObject, state: RuntimeState) {
    for (resourceId in obj.resourceIds) {
        val resource = state.resourcesById[resourceId] ?: continue
        when {
            resource.isEmbeddable -> EmbedWebView(
                source = resource.source,
                modifier = Modifier.fillMaxWidth().height(180.dp).padding(top = 4.dp),
            )
            resource.isExternalReference -> Text(
                externalReferenceText(resource),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * An Object's own canonical content.body (dev.elonn canonical/object.md, Content body): an
 * ordered list of content nodes a Runtime renders generically, with zero Service-specific
 * interpretation, before ever falling back to the Object's bare summary text -- the same
 * vocabulary and the same precedence web.elonn.local's canonicalBodyNodes()/contentTreeNodes()
 * already use. World Dataset refactor step 9 (Runtime completion): this Runtime previously had
 * no renderer for it at all and only ever showed summary.
 */
/**
 * An interpreted web document (Find's find.open result, dev.elonn canonical/html.md,
 * "Semantic regions") is partitioned into regions, not one flat content tree. `focusedRegion` is
 * World's own state for this container (the container's own state.region, canonical/context.md,
 * "Recognized detail: region focus") -- this composable reads it, it does not track or decide
 * which region is shown. Mirrors web.elonn.local's documentNode()/unity.elonn.app's
 * RenderDocument() exactly: a document with more than one region always shows the region list
 * first until World reports one focused; a single-region document (no landmark structure at
 * all) renders it directly, since a list of one has nothing to choose between.
 */
@Composable
private fun DocumentBody(
    obj: WorldObject,
    focusedRegion: String,
    onFocusRegion: (String, String) -> Unit,
    state: RuntimeState,
    dispatch: (String, JSONObject) -> Unit,
) {
    val regions = obj.content.optJSONArray("regions") ?: return
    var selectedContent: JSONArray? = null
    if (focusedRegion.isNotBlank()) {
        for (i in 0 until regions.length()) {
            val region = regions.optJSONObject(i) ?: continue
            if (region.optString("key") == focusedRegion) {
                selectedContent = region.optJSONArray("content")
                break
            }
        }
    }

    when {
        regions.length() > 1 && selectedContent != null -> BodyContentNodes(selectedContent, state, dispatch)
        regions.length() > 1 -> DocumentRegionList(regions, obj.id, onFocusRegion)
        regions.length() == 1 -> BodyContentNodes(regions.optJSONObject(0)?.optJSONArray("content") ?: JSONArray(), state, dispatch)
    }
}

private val DocumentRegionLabels = mapOf(
    "header" to "Header",
    "navigation" to "Navigation",
    "main" to "Main content",
    "sidebar" to "Sidebar",
    "secondary_sidebar" to "Secondary sidebar",
    "footer" to "Footer",
)

/**
 * Each row dispatches world.focus_region naming this container and the region key -- a real
 * World Call, not a Runtime-local view switch (same reasoning as unity.elonn.app's
 * RenderDocumentRegionList). Returning to this list needs no dedicated control here: focusing a
 * region advances the container's depth, so FloatingWindow's own back control (shown once
 * canGoBack is true) already pops it.
 */
@Composable
private fun DocumentRegionList(regions: JSONArray, objectId: String, onFocusRegion: (String, String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ElonnSpacing.xs)) {
        for (i in 0 until regions.length()) {
            val key = regions.optJSONObject(i)?.optString("key").orEmpty()
            if (key.isBlank()) continue
            TextButton(onClick = { onFocusRegion(objectId, key) }) {
                Text(DocumentRegionLabels[key] ?: key)
            }
        }
    }
}

@Composable
private fun BodyContentNodes(nodes: JSONArray, state: RuntimeState, dispatch: (String, JSONObject) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ElonnSpacing.sm)) {
        for (i in 0 until nodes.length()) {
            val node = nodes.optJSONObject(i) ?: continue
            BodyContentNode(node, state, dispatch)
        }
    }
}

/**
 * A `group`/`section` node's own `presentation.layout` (dev.elonn canonical/object.md,
 * Content presentation; RuntimeModel.kt's own presentationLayout()) -- `row` maps to this
 * Runtime's own Row arrangement; `column`, absence, or any other value keeps the existing
 * Column default, the same way an unrecognized `role` value already degrades.
 */
@Composable
private fun BodyContentGroup(nodes: JSONArray, layout: String, state: RuntimeState, dispatch: (String, JSONObject) -> Unit) {
    if (layout == "row") {
        Row(horizontalArrangement = Arrangement.spacedBy(ElonnSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until nodes.length()) {
                val node = nodes.optJSONObject(i) ?: continue
                BodyContentNode(node, state, dispatch)
            }
        }
    } else {
        BodyContentNodes(nodes, state, dispatch)
    }
}

/**
 * A content node's own `presentation.color` (dev.elonn canonical/object.md, Content
 * presentation; RuntimeModel.kt's own parseCanonicalHexColor()) -- applied as this element's
 * own text color, nothing more. Null (absent or not well-formed) means no opinion; the
 * caller's own default Text color (Color.Unspecified) applies.
 */
private fun presentationTextColor(node: JSONObject): Color {
    val hex = node.optJSONObject("presentation")?.optString("color").orEmpty()
    if (hex.isBlank()) return Color.Unspecified
    val argb = parseCanonicalHexColor(hex) ?: return Color.Unspecified
    return Color(argb)
}

@Composable
private fun BodyContentNode(node: JSONObject, state: RuntimeState, dispatch: (String, JSONObject) -> Unit) {
    when (node.optString("node")) {
        "heading" -> Text(node.optString("text"), style = MaterialTheme.typography.titleSmall, color = presentationTextColor(node))
        "paragraph" -> Text(node.optString("text"), style = MaterialTheme.typography.bodyMedium, color = presentationTextColor(node))
        // group has no semantic label of its own; section's `kind` is content-level
        // semantics, not presentation (object.md, Content body) -- neither is rendered
        // differently here yet, both just recurse their own content in order, except for
        // their own optional presentation.layout (BodyContentGroup, above).
        "group", "section" -> BodyContentGroup(node.optJSONArray("content") ?: JSONArray(), presentationLayout(node), state, dispatch)
        "list" -> BodyList(node, state, dispatch)
        "media" -> BodyMedia(node, state)
        // action.md, Containment; object.md, Actions not placed in body: references one entry
        // in the same Object's own `actions` by id -- rendered exactly where this node sits in
        // `body`, same as any other node. World guarantees every Action is referenced
        // somewhere; a reference that still fails to resolve renders nothing, the same as an
        // unresolved `media` reference, rather than guessing.
        "action" -> state.actionsById[node.optString("action_id")]?.let { ActionNode(it, state, dispatch) }
    }
}

@Composable
private fun BodyList(node: JSONObject, state: RuntimeState, dispatch: (String, JSONObject) -> Unit) {
    val ordered = node.optBoolean("ordered", false)
    val items = node.optJSONArray("items") ?: JSONArray()
    Column(verticalArrangement = Arrangement.spacedBy(ElonnSpacing.sm)) {
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            Row {
                Text(if (ordered) "${i + 1}. " else "• ", style = MaterialTheme.typography.bodyMedium)
                BodyContentNodes(item.optJSONArray("content") ?: JSONArray(), state, dispatch)
            }
        }
    }
}

/** A `media` node's own `resource` field names a promoted Resource -- the same
 * Elonn-constructed, provider-table-vetted boundary ResourceLines already resolves through,
 * never a raw URL on the node itself (mirrors web.elonn.local's resourceById/documentMedia). */
@Composable
private fun BodyMedia(node: JSONObject, state: RuntimeState) {
    val resource = state.resourcesById[node.optString("resource_or_object_ref")] ?: return
    when {
        resource.isImage -> RemoteImage(
            url = resource.source,
            maxHeight = 180.dp,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        resource.isEmbeddable -> EmbedWebView(
            source = resource.source,
            modifier = Modifier.fillMaxWidth().height(180.dp).padding(top = 4.dp),
        )
        resource.isAudio -> NativeAudioPlayer(
            resource = resource,
            node = node,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        resource.isExternalReference -> Text(
            externalReferenceText(resource),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * Native playback for an `audio`-kind Resource (dev.elonn canonical/audio.md), general-purpose
 * Runtime capability -- not specific to Demo's narration, the first real caller of it. Mirrors
 * web.elonn.local's documentMedia()/applyMediaBehavior(): a real, always-controllable player
 * (play/pause here; a browser's native `<audio controls>` there), with `behavior.autoplay`/
 * `behavior.loop` (object.md, Behavior) honored but never forced -- a blocked or failed
 * autoplay still leaves a working control, never a broken or missing one.
 *
 * This composable instance is itself scoped to one resource id by its caller's own node key
 * (BodyContentNode's `when` branch is re-entered per node on every recomposition of the same
 * body), so "already auto-started" is this instance's own remembered state -- unlike Web,
 * which rebuilds its whole DOM on every render and so must track already-triggered keys
 * itself, Compose does not need a separate key set here.
 */
@Composable
private fun NativeAudioPlayer(resource: WorldResource, node: JSONObject, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var hasAutoStarted by remember(resource.id) { mutableStateOf(false) }
    var isPlaying by remember(resource.id) { mutableStateOf(false) }
    var isPrepared by remember(resource.id) { mutableStateOf(false) }
    val player = remember(resource.id) {
        android.media.MediaPlayer().apply {
            setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }
    }

    DisposableEffect(resource.id) {
        onDispose { player.release() }
    }

    LaunchedEffect(resource.id, resource.source) {
        try {
            player.setDataSource(mediaPlayerDataSourceFor(context, resource.id, resource.source))
            player.isLooping = mediaLoopRequested(node)
            player.setOnCompletionListener { isPlaying = false }
            player.setOnPreparedListener {
                isPrepared = true
                if (mediaAutoplayRequested(node) && !hasAutoStarted) {
                    hasAutoStarted = true
                    isPlaying = true
                    player.start()
                }
            }
            player.prepareAsync()
        } catch (error: Exception) {
            // An unreachable or malformed source (network unavailable, a Storage URL that
            // expired) is a real, expected possible outcome for a best-effort playback
            // request -- never a reason to crash this Runtime over optional narration audio.
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ElonnSpacing.sm),
        modifier = modifier,
    ) {
        Button(
            enabled = isPrepared,
            onClick = {
                if (isPlaying) {
                    player.pause()
                } else {
                    player.start()
                }
                isPlaying = !isPlaying
            },
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
        Text(
            resource.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
        )
    }
}

/**
 * `android.media.MediaPlayer.setDataSource(String)` accepts a file path or an http(s)/content
 * Uri, never a `data:` URI -- exactly the form an `audio` Resource's `content.source` carries
 * (dev.elonn canonical/audio.md) when its bytes are embedded directly rather than left as a
 * Storage URL this Runtime could never authenticate to fetch itself. A `data:` source is
 * decoded once into this Runtime's own cache dir and that file's path returned instead; any
 * other source (a plain http(s) URL) is passed through unchanged.
 */
private fun mediaPlayerDataSourceFor(context: android.content.Context, resourceId: String, source: String): String {
    if (!source.startsWith("data:")) {
        return source
    }

    val encoded = source.substringAfter(",", "")
    val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
    val file = java.io.File(context.cacheDir, "native-audio-" + resourceId.hashCode().toString() + ".bin")
    file.writeBytes(bytes)
    return file.absolutePath
}

private fun domainOf(url: String): String = try {
    java.net.URI(url).host ?: url
} catch (e: Exception) {
    url
}

/**
 * The tapped Object's own local open Action (action.md: type open/open_object, a real
 * operation_invocation), if it has one. Mirrors web.elonn.local's web-runtime.js
 * openActionForObject() exactly -- an Object whose real content needs a Service call the first
 * time (a message thread, a document, ...) must have that Action dispatched, not world.focus,
 * which only re-presents the current snapshot with no Service call at all.
 */
private fun openActionForObject(objectId: String, state: RuntimeState): RuntimeAction? =
    state.objectsById[objectId]?.actionIds
        ?.mapNotNull { state.actionsById[it] }
        ?.firstOrNull { (it.type == "open" || it.type == "open_object") && it.operationInvocation != null }

/**
 * An opened container's own state.members (object.md, context.md): the ids of the content
 * World currently shows inside it, a mix of Collection and Object ids -- the mechanism behind
 * e.g. a Service dashboard's direct operation result (world.elonn's Composer.
 * withSynthesizedContainer()), which has no content/body of its own and renders purely through
 * members. Mirrors web.elonn.local's state-indexer.js openedObjects()/unity.elonn.app's
 * RuntimeInterpreter.ResolveCarryObjects(): split members by which index they resolve in, render
 * each member Collection's own items first, then only the loose member Objects not already shown
 * that way (a conversation lists its messages both as a Collection and as loose member Objects;
 * rendering both in full would show every message twice).
 */
@Composable
private fun MemberContent(obj: WorldObject, state: RuntimeState, onSelect: (String) -> Unit) {
    val members = obj.state?.members ?: return
    if (members.isEmpty()) return
    val shown = HashSet<String>()
    val memberCollections = members.mapNotNull { state.collectionsById[it] }
    val memberObjects = members.filter { it != obj.id }.mapNotNull { state.objectsById[it] }
    Column(modifier = Modifier.padding(top = 4.dp)) {
        for (collection in memberCollections) {
            for (itemId in collection.itemIds) {
                val item = state.objectsById[itemId] ?: continue
                if (shown.add(itemId)) ObjectRow(item, state, onSelect)
            }
        }
        for (member in memberObjects) {
            if (shown.add(member.id)) ObjectRow(member, state, onSelect)
        }
    }
}

/**
 * One Action, rendered exactly where its `action` body node sits (dev.elonn canonical/object.md,
 * Content body; Actions not placed in body) -- a simple action is a button, one with arguments
 * gets a real form, a blocked one shows World's reason, not nothing (action.md). There is
 * nothing here to group or order: `body` already placed this node; two adjacent `action` nodes
 * simply render as two adjacent ActionNodes, with no column/row decision made on their behalf.
 */
@Composable
private fun ActionNode(action: RuntimeAction, state: RuntimeState, onDispatch: (String, JSONObject) -> Unit) {
    when {
        action.isSimpleAction -> TextButton(onClick = { onDispatch(action.label, action.operationInvocation!!) }) { Text(action.label) }
        action.needsForm -> ActionForm(action, state.formContent, onDispatch)
        !action.enabled -> Column(modifier = Modifier.padding(vertical = 2.dp)) {
            Text(action.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.5f))
            if (action.reason.isNotBlank()) {
                Text(action.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.5f))
            }
        }
    }
}

/**
 * Per-argument editable state for one open ActionForm. Only the field matching the
 * argument's own declared `type` is ever read back on submit -- the others just sit unused,
 * simpler than a sealed class per type for a handful of fields. Initialized once per Action
 * (dev.elonn canonical/action.md, Initial values): payload[key] if present (null ->
 * deliberately empty, no default fallback; any other value used exactly as given) -- else the
 * Contract's declared default -- else empty. Never reads the target Object's own content (the
 * guess web.elonn.local/unity.elonn.app used before this same migration
 * (decision.generic_form_payload_initialization_option_a_20261025, agents.elonn.com) removed
 * it there too).
 */
private class ArgumentFieldState {
    var text by mutableStateOf("")
    var boolValue by mutableStateOf(false)
    val arrayItems = mutableStateListOf<String>()
}

@Composable
private fun ActionForm(action: RuntimeAction, formContent: FormContent, onDispatch: (String, JSONObject) -> Unit) {
    val invocation = action.operationInvocation ?: return
    val arguments = invocation.optJSONObject("arguments") ?: JSONObject()
    val payload = invocation.optJSONObject("payload")
    val keys = action.argumentKeys.filter { arguments.optJSONObject(it)?.optString("type") != "geo_point" }

    // geo_point ("a real map with a pickable or draggable point") and drawing_operation ("a
    // live drawing surface") both need real, substantial capabilities this Runtime does not
    // have yet (a mapping dependency; a canvas-based stroke-capture surface matching web/
    // Unity's own) -- skipped here rather than rendered wrong, same as web.elonn.local/
    // unity.elonn.app in this same pass (next_step.geo_point_map_widget_dependency_choice_
    // 20261025 on agents.elonn.com covers geo_point; drawing_operation is a separate, larger,
    // not-yet-scoped gap).
    val fieldStates = remember(action.id) {
        keys.associateWith { key ->
            val spec = arguments.optJSONObject(key) ?: JSONObject()
            val type = spec.optString("type", "string")
            val format = spec.optJSONObject("constraints")?.optString("format").orEmpty()
            val hasPayloadKey = payload != null && payload.has(key)
            val rawValue: Any? = if (hasPayloadKey) {
                payload!!.opt(key).takeUnless { it == null || it == JSONObject.NULL }
            } else {
                spec.opt("default").takeUnless { it == null || it == JSONObject.NULL }
            }
            val fieldState = ArgumentFieldState()
            when (type) {
                "boolean" -> fieldState.boolValue = rawValue as? Boolean ?: false
                "array" -> {
                    val items = rawValue as? JSONArray
                    if (items != null) for (i in 0 until items.length()) fieldState.arrayItems.add(items.optString(i))
                }
                else -> {
                    // constraints.format: "password" is the one canonical way to declare
                    // masked, never-prefilled input (contract-authoring-guide.md) -- never
                    // seeded from rawValue even when technically present.
                    fieldState.text = if (format == "password") "" else rawValue?.toString().orEmpty()
                }
            }
            fieldState
        }
    }

    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(action.label, style = MaterialTheme.typography.labelLarge)
        for (key in keys) {
            val spec = arguments.optJSONObject(key) ?: JSONObject()
            val type = spec.optString("type", "string")
            val format = spec.optJSONObject("constraints")?.optString("format").orEmpty()
            val label = spec.optString("label", key)
            val fieldState = fieldStates.getValue(key)
            when {
                type == "boolean" -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                ) {
                    Text(label, modifier = Modifier.weight(1f))
                    Switch(checked = fieldState.boolValue, onCheckedChange = { fieldState.boolValue = it })
                }
                type == "array" -> ArrayArgumentField(label, fieldState.arrayItems, formContent)
                type == "datetime" -> DateTimeArgumentField(label, fieldState)
                type == "integer" || type == "number" -> OutlinedTextField(
                    value = fieldState.text,
                    onValueChange = { fieldState.text = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
                format == "password" -> OutlinedTextField(
                    value = fieldState.text,
                    onValueChange = { fieldState.text = it },
                    label = { Text(label) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
                format == "markdown" -> OutlinedTextField(
                    value = fieldState.text,
                    onValueChange = { fieldState.text = it },
                    label = { Text(label) },
                    singleLine = false,
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
                else -> OutlinedTextField(
                    value = fieldState.text,
                    onValueChange = { fieldState.text = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
        }
        TextButton(onClick = {
            val existingPayload = invocation.optJSONObject("payload")
            val submittedPayload = if (existingPayload != null) JSONObject(existingPayload.toString()) else JSONObject()
            for (key in keys) {
                val spec = arguments.optJSONObject(key) ?: JSONObject()
                val type = spec.optString("type", "string")
                val fieldState = fieldStates.getValue(key)
                // runtime-authoring-guide.md, Serialization: a Contract-declared type's real
                // JSON shape, never a stringified form of it.
                when (type) {
                    "boolean" -> submittedPayload.put(key, fieldState.boolValue)
                    "integer" -> submittedPayload.put(key, fieldState.text.toLongOrNull() ?: JSONObject.NULL)
                    "number" -> submittedPayload.put(key, fieldState.text.toDoubleOrNull() ?: JSONObject.NULL)
                    "array" -> submittedPayload.put(key, JSONArray(fieldState.arrayItems.toList()))
                    else -> submittedPayload.put(key, fieldState.text)
                }
            }
            val filledInvocation = JSONObject(invocation.toString()).apply {
                remove("arguments")
                put("payload", submittedPayload)
            }
            onDispatch(action.label, filledInvocation)
        }) { Text(action.formSubmitLabel) }
    }
}

/**
 * A canonical `array` argument (contract-authoring-guide.md, Operation Argument Schemas;
 * runtime-authoring-guide.md, Argument types: "a list value"): one text row per item,
 * Add/Remove buttons, World-owned labels (FormContent) -- never a single opaque text box.
 */
@Composable
private fun ArrayArgumentField(label: String, items: MutableList<String>, formContent: FormContent) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        items.forEachIndexed { index, value ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { items[index] = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { items.removeAt(index) }) { Text(formContent.arrayRemoveLabel) }
            }
        }
        TextButton(onClick = { items.add("") }) { Text(formContent.arrayAddLabel) }
    }
}

/**
 * A canonical `datetime` argument (runtime-authoring-guide.md, Argument types: "a date and
 * time picker... Do not render it as free text"). Produces the naive wall-clock string the
 * Contract declares (e.g. "2026-09-16T21:09:20"), never a timezone-bearing one -- Material3's
 * DatePicker/TimePicker both already work in wall-clock terms (DatePicker's epoch millis are
 * UTC-midnight for the selected calendar day; TimePicker's hour/minute carry no zone), so
 * neither needs any device-timezone conversion to produce one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeArgumentField(label: String, fieldState: ArgumentFieldState) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingDateMillis by remember { mutableStateOf<Long?>(null) }

    OutlinedTextField(
        value = fieldState.text,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        trailingIcon = { TextButton(onClick = { showDatePicker = true }) { Text("Pick") } },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )

    if (showDatePicker) {
        val dateState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pendingDateMillis = dateState.selectedDateMillis
                    showDatePicker = false
                    showTimePicker = true
                }) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = dateState) }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState()
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = pendingDateMillis
                    if (millis != null) {
                        val date = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        fieldState.text = "%04d-%02d-%02dT%02d:%02d:00".format(
                            date.year, date.monthValue, date.dayOfMonth, timeState.hour, timeState.minute,
                        )
                    }
                    showTimePicker = false
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
            text = { TimePicker(state = timeState) },
        )
    }
}

/**
 * A Finding, per finding.md/layout.md: a compact card referencing an Object,
 * not the Object itself. "A Finding does not duplicate the Object it
 * references" and "Focusing a Finding opens the Object [...] on Carry" --
 * the full Object (its Resources, its Actions, an embedded WebView) belongs
 * to that opened-on-Carry presentation (the FloatingWindow body in
 * SpaceView), never to its Results-pane row. Rendering an Object's full
 * Resources/Actions here was a real bug: searching "profile" surfaced the
 * member's account Dashboard Object as a Finding, and this row rendered
 * every one of its argument forms (Save profile, Save messaging preference,
 * Manage CalDAV passwords, Log out) inline in the results list instead of a
 * title/summary card the member taps to open.
 */
@Composable
private fun ObjectRow(
    obj: WorldObject,
    state: RuntimeState,
    onSelect: (String) -> Unit,
) {
    val selected = obj.id == state.selectedObjectId
    val sourceText = firstExternalReferenceText(obj, state)
    val meta = compactBodyText(obj)
    // decision.thumbnail_is_a_media_node_not_a_canonical_field_20261024: a compact card's own
    // preview image, the same first-eligible-image-media-node-in-content.body rule every
    // compact card uses -- not the Object's full Resources/Actions, which this row
    // deliberately never renders (see class doc comment above).
    val previewResource = firstImageMediaResource(obj, state)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(obj.id) }
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(ElonnRadius.card),
            )
            .border(
                ElonnBorderWidth,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(ElonnRadius.card),
            )
            .padding(vertical = ElonnSpacing.xs, horizontal = ElonnSpacing.sm),
    ) {
        if (previewResource != null) {
            RemoteImage(
                url = previewResource.source,
                maxHeight = 120.dp,
            )
        }
        if (obj.title.isNotBlank()) {
            Text(obj.title, style = MaterialTheme.typography.titleMedium)
        }
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (sourceText != null) {
            Text(
                sourceText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * A collection-kind Finding (finding.md), e.g. Maps' results for a query -- a titled group of
 * Object rows, not a single Object. Mirrors web.elonn.local's collectionNode(): title, summary
 * (when there's content to summarize), then each contained Object as its own row.
 */
@Composable
private fun CollectionFinding(
    collection: WorldCollection,
    state: RuntimeState,
    onSelect: (String) -> Unit,
) {
    val items = collection.itemIds.mapNotNull { state.objectsById[it] }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ElonnSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(ElonnSpacing.xs),
    ) {
        if (collection.title.isNotBlank()) {
            Text(collection.title, style = MaterialTheme.typography.titleSmall)
        }
        if (collection.summary.isNotBlank() && items.isNotEmpty()) {
            Text(collection.summary, style = MaterialTheme.typography.bodySmall)
        }
        if (items.isEmpty()) {
            Text("No results.", style = MaterialTheme.typography.bodySmall)
        } else {
            items.forEach { obj -> ObjectRow(obj, state, onSelect) }
        }
    }
}
