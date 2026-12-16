package com.elonn.androidxr.core

import org.json.JSONObject

/**
 * Ported against dev.elonn.local's canonical docs (object.md, dataset.md,
 * finding.md, placement.md, action.md, context.md, resource.md) and verified
 * against web.elonn.local's actual runtime-kit (dataset-parser.js,
 * state-indexer.js, web-renderer.js) -- not inferred from xreal.elonn.app's
 * Unity code alone, which this session found to have real gaps of its own.
 */
data class WorldObject(
    val id: String,
    val type: String,
    val title: String,
    val summary: String,
    val content: JSONObject,
    val resourceIds: List<String> = emptyList(),
    val actionIds: MutableList<String> = mutableListOf(),
    /**
     * The real-world position this Object is placed at, read from its own `space` Placement's
     * content.position (dev.elonn canonical/placement.md, Space position) -- never from the
     * Object's own content. An Object's own descriptive geographic data, if it ever carries any,
     * and its Placement's position are different facts and are never collapsed into one field
     * (placement.md: "the two are different facts and are never collapsed into one field").
     * RuntimeInterpreter.apply() attaches this after placements are parsed; null for an Object
     * with no `space` Placement, or one with no position.
     */
    val location: Pair<Double, Double>? = null,
    /**
     * This Object's own navigation position on Carry (object.md, Structure) -- depth/history/
     * subject/region/members. Lives directly on the Object record now, not in a separate
     * Object-id-keyed structure elsewhere in the Dataset; null until the Object is first opened.
     */
    val state: NavigationEntry? = null,
)

/**
 * resource.md: a Resource is never a loose URL a Runtime reads to decide
 * what to do. Only a `kind == "embed"` Resource is an Elonn-constructed,
 * provider-table-vetted executable target (oembed.md) safe to actually load;
 * anything else following an external `source` is presented as a reference
 * only (web.elonn.local's externalRef -- domain shown, no navigation at
 * all), never fetched or embedded by this Runtime.
 */
data class WorldResource(
    val id: String,
    val kind: String,
    val source: String,
    val label: String,
    /**
     * The Resource's own full content, same as WorldObject.content -- href/kind/label below are a
     * media-resource-only convenience projection, not the whole shape; any consumer whose Resource
     * type carries its own structured content reads it from here, never adds its own narrower
     * field set to this class.
     */
    val content: JSONObject = JSONObject(),
) {
    val isEmbeddable: Boolean get() = kind == "embed" && source.isNotBlank()
    // resource.md, Preview presentation: a Runtime presents a Resource whose own declared
    // kind identifies it as an image as a visual preview, from the Resource's own kind alone
    // -- never inferred from the owning Service or the field name that referenced it.
    val isImage: Boolean get() = kind == "image" && source.isNotBlank()
    // dev.elonn canonical/audio.md: an `audio` Resource's `source` is a Storage-backed
    // retrieval URL (storage.elonn.local), the same provenance as any other stored-byte
    // Resource -- not a third-party embed, so it is fetched directly, unlike isEmbeddable.
    val isAudio: Boolean get() = kind == "audio" && source.isNotBlank()
    val isExternalReference: Boolean get() = !isEmbeddable && !isImage && !isAudio && source.startsWith("http")
}

/**
 * The first eligible image media node in an Object's content.body, in document order
 * (dev.elonn canonical/object.md, Content body; decision.thumbnail_is_a_media_node_not_a_
 * canonical_field_20261024), resolved against the Dataset's flat resources list. Used both
 * for a compact card's own preview and for BodyMedia's opened-panel rendering -- never a
 * Service-specific content.thumbnail field, and never inferred by scanning an Object's
 * Resources for one that merely looks like an image.
 */
fun firstImageMediaResource(obj: WorldObject, state: RuntimeState): WorldResource? {
    val node = firstImageMediaNode(obj.content.optJSONArray("body")) ?: return null
    val resourceId = node.optString("resource_or_object_ref")
    if (resourceId.isBlank()) return null
    return state.resourcesById[resourceId]
}

private fun firstImageMediaNode(nodes: org.json.JSONArray?): JSONObject? =
    firstMatchingBodyNode(nodes) { node -> node.optString("node") == "media" && node.optString("kind") == "image" }

/**
 * A compact card's condensed text (grid/result row, roster row, sequence row alike): the
 * Object's own canonical summary when present, else the first real text already in its
 * content.body -- never a fabricated summary, and never the Object's raw type. Mirrors
 * web.elonn.local's compactBodyText()/firstBodyText(), reusing the same firstMatchingBodyNode()
 * traversal firstImageMediaResource() uses for thumbnails. Presentation choice for limited
 * space, not a derived summary field (decision.summary_is_descriptive_not_a_content_excerpt_
 * 20261024, which explicitly permits exactly this).
 */
fun compactBodyText(obj: WorldObject): String {
    if (obj.summary.isNotBlank()) return obj.summary
    val node = firstMatchingBodyNode(obj.content.optJSONArray("body")) { node ->
        (node.optString("node") == "paragraph" || node.optString("node") == "heading") && node.optString("text").isNotBlank()
    } ?: return ""
    return node.optString("text")
}

/**
 * The one traversal every "find the first X in content.body" need shares -- depth-first,
 * document order, recursing through group/section/list. A compact or opened presentation
 * never hand-rolls its own partial walk of the content-node vocabulary (object.md, Content
 * body); it asks this for the first node matching what it needs, so every such need stays
 * consistent with what a full body render would show first, and with each other.
 */
private fun firstMatchingBodyNode(nodes: org.json.JSONArray?, predicate: (JSONObject) -> Boolean): JSONObject? {
    if (nodes == null) return null
    for (index in 0 until nodes.length()) {
        val node = nodes.optJSONObject(index) ?: continue
        if (predicate(node)) return node
        val kind = node.optString("node")
        if (kind == "section" || kind == "group") {
            val found = firstMatchingBodyNode(node.optJSONArray("content"), predicate)
            if (found != null) return found
        }
        if (kind == "list") {
            val items = node.optJSONArray("items") ?: continue
            for (itemIndex in 0 until items.length()) {
                val item = items.optJSONObject(itemIndex) ?: continue
                val found = firstMatchingBodyNode(item.optJSONArray("content"), predicate)
                if (found != null) return found
            }
        }
    }
    return null
}

/**
 * The same depth-first, document-order traversal firstMatchingBodyNode() uses, collecting
 * every match instead of stopping at the first -- used where more than one content.body node
 * can carry the same request at once (speechRequestedNodes(), below).
 */
private fun allMatchingBodyNodes(nodes: org.json.JSONArray?, predicate: (JSONObject) -> Boolean): List<JSONObject> {
    val found = mutableListOf<JSONObject>()
    if (nodes == null) return found
    for (index in 0 until nodes.length()) {
        val node = nodes.optJSONObject(index) ?: continue
        if (predicate(node)) found.add(node)
        val kind = node.optString("node")
        if (kind == "section" || kind == "group") {
            found.addAll(allMatchingBodyNodes(node.optJSONArray("content"), predicate))
        }
        if (kind == "list") {
            val items = node.optJSONArray("items") ?: continue
            for (itemIndex in 0 until items.length()) {
                val item = items.optJSONObject(itemIndex) ?: continue
                found.addAll(allMatchingBodyNodes(item.optJSONArray("content"), predicate))
            }
        }
    }
    return found
}

/**
 * Every content.body node requesting `behavior.speech` (dev.elonn canonical/object.md,
 * Behavior) -- a node-level request any Service may make on any text-bearing node, distinct
 * from the Object-level content.narration ElonnApp's own narration effect already speaks.
 * Text-bearing only: a node with no text has nothing to speak regardless of the request.
 */
fun speechRequestedNodes(obj: WorldObject): List<JSONObject> =
    allMatchingBodyNodes(obj.content.optJSONArray("body")) { node ->
        node.optJSONObject("behavior")?.optBoolean("speech", false) == true && node.optString("text").isNotBlank()
    }

/**
 * A `group`/`section` node's own `presentation.layout` (dev.elonn canonical/object.md,
 * Content presentation) -- `row` or `column`; absence, or any other value, is reported as
 * blank so a caller falls back to its own existing default rather than branching on an
 * unrecognized value here.
 */
fun presentationLayout(node: JSONObject): String =
    node.optJSONObject("presentation")?.optString("layout").orEmpty()

/**
 * A content node's own `presentation.color` (dev.elonn canonical/object.md, Content
 * presentation) -- an RGB/RGBA hex string, `#RGB`/`#RGBA`/`#RRGGBB`/`#RRGGBBAA`, the same
 * channel order CSS and every other Runtime read it in. Returns a packed ARGB int (Android's
 * own native color representation) or null for anything not a well-formed canonical color --
 * World has already validated this (world.elonn's Composer::sanitizedPresentation()), but a
 * Runtime never assumes an upstream guarantee it can cheaply verify itself. Pure int math, no
 * android.graphics.Color.parseColor() call: that method accepts only 6/8-digit AARRGGBB,
 * neither the 3/4-digit short forms nor RGBA channel order this canonical vocabulary uses.
 */
fun parseCanonicalHexColor(hex: String): Int? {
    val digits = hex.removePrefix("#")
    val expanded = when (digits.length) {
        3 -> digits.map { "$it$it" }.joinToString("") + "ff"
        4 -> digits.map { "$it$it" }.joinToString("")
        6 -> digits + "ff"
        8 -> digits
        else -> return null
    }
    if (!Regex("^[0-9a-fA-F]{8}$").matches(expanded)) {
        return null
    }
    val r = expanded.substring(0, 2).toInt(16)
    val g = expanded.substring(2, 4).toInt(16)
    val b = expanded.substring(4, 6).toInt(16)
    val a = expanded.substring(6, 8).toInt(16)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * A `media` node's own `behavior.autoplay`/`behavior.loop` (dev.elonn canonical/object.md,
 * Behavior) -- applies only to a `media` node, the same scope Web's applyMediaBehavior()
 * reads. Absence means no request; a caller applies its own default.
 */
fun mediaAutoplayRequested(node: JSONObject): Boolean =
    node.optJSONObject("behavior")?.optBoolean("autoplay", false) == true

fun mediaLoopRequested(node: JSONObject): Boolean =
    node.optJSONObject("behavior")?.optBoolean("loop", false) == true

data class RuntimeAction(
    val id: String,
    val type: String,
    val label: String,
    val submitLabel: String,
    val operationInvocation: JSONObject?,
    val enabled: Boolean,
    val reason: String,
) {
    /** action.md: an entry with no operation_invocation is not a canonical Action. */
    val isDispatchable: Boolean get() = enabled && operationInvocation != null

    /** A form's own submit button text, if the action declared one; the action's own label otherwise (mirrors web.elonn.local's operationForm()). */
    val formSubmitLabel: String get() = submitLabel.ifBlank { label }

    val argumentKeys: List<String>
        get() = operationInvocation?.optJSONObject("arguments")?.keys()?.asSequence()?.toList().orEmpty()

    /** Dispatchable with no argument schema -- a plain one-tap button. */
    val isSimpleAction: Boolean get() = isDispatchable && argumentKeys.isEmpty()

    /** Dispatchable but needs input first -- rendered as a real form, not a bare button. */
    val needsForm: Boolean get() = isDispatchable && argumentKeys.isNotEmpty()
}

data class WorldCollection(
    val id: String,
    val type: String,
    val title: String,
    val summary: String,
    val itemIds: List<String>,
)

/** placement.md: "A Placement positions one Object, never a Collection" -- objectId only. */
private data class WorldPlacement(
    val type: String,
    val objectId: String,
    val position: Pair<Double, Double>?,
)

data class ZoneState(
    val objectIds: List<String> = emptyList(),
    /** Object id -> (latitude, longitude), for every Object in this zone with a real position. */
    val positions: Map<String, Pair<Double, Double>> = emptyMap(),
) {
    val isEmpty: Boolean get() = objectIds.isEmpty()
}

data class FindingEntry(val kind: String, val id: String)

/**
 * An Object's own `state` (object.md, Structure): per-Object navigation state World owns for
 * an Object opened on Carry. `history` isn't carried across in full here (only its presence
 * matters, for the back control); depth/subject/region are read but not yet acted on.
 * `members` lists the ids of the content World currently shows inside this
 * container (web.elonn.local's state-indexer.js openedObjects()/unity.elonn.app's
 * RuntimeInterpreter.ReadNavigation()) -- a mix of Object and Collection ids, split
 * by which index they resolve in when rendering (MainActivity.kt's MemberContent()).
 * Without this, a container World populates purely through members (e.g. a Service
 * dashboard's direct operation result, world.elonn's Composer.withSynthesizedContainer())
 * renders with nothing inside, even though its own content/summary/body are empty by
 * design and its real content lives entirely in these members.
 */
data class NavigationEntry(
    val depth: Int,
    val hasHistory: Boolean,
    val subject: String,
    val region: String,
    val members: List<String> = emptyList(),
)

/** dataset.md: World's own single resolved severity+message for this Dataset. */
data class DatasetStatus(val severity: String, val message: String)

data class RuntimeState(
    val datasetId: String,
    val threadId: String,
    val objectsById: Map<String, WorldObject>,
    val collectionsById: Map<String, WorldCollection>,
    val actionsById: Map<String, RuntimeAction>,
    val resourcesById: Map<String, WorldResource>,
    val space: ZoneState,
    val carry: ZoneState,
    val findings: List<FindingEntry>,
    val selectedObjectId: String,
    val status: DatasetStatus,
    val theme: ResolvedTheme,
    val findContent: FindContent,
    val objectContent: ObjectContent,
    val formContent: FormContent,
) {
    companion object {
        val Empty = RuntimeState(
            datasetId = "",
            threadId = "",
            objectsById = emptyMap(),
            collectionsById = emptyMap(),
            actionsById = emptyMap(),
            resourcesById = emptyMap(),
            space = ZoneState(),
            carry = ZoneState(),
            findings = emptyList(),
            selectedObjectId = "",
            status = DatasetStatus("ok", ""),
            theme = ResolvedTheme.Empty,
            findContent = FindContent.Empty,
            objectContent = ObjectContent.Empty,
            formContent = FormContent.Empty,
        )
    }
}

/**
 * Parses a raw canonical World Dataset (POST /world/call response) into a
 * RuntimeState.
 */
object RuntimeInterpreter {

    fun apply(dataset: JSONObject): RuntimeState {
        val actionsById = LinkedHashMap<String, RuntimeAction>()
        val objectsById = readObjects(dataset.optJSONArray("objects"), actionsById)
        val collectionsById = readCollections(dataset.optJSONArray("collections"))
        val resourcesById = readResources(dataset.optJSONArray("resources"))
        val placements = readPlacements(dataset.optJSONArray("placements"))

        val space = resolveZone("space", placements, objectsById)
        val carry = resolveZone("carry", placements, objectsById)
        // A space Placement's own content.position (never the Object's own content) is where a
        // marker's real-world coordinates live (placement.md, Space position) -- attach it onto
        // the matching WorldObject here, once, so every existing consumer of
        // [WorldObject.location] (ClassicArSpace.kt, ArCorePassthrough.kt) is unaffected.
        val positionedObjectsById = if (space.positions.isEmpty()) {
            objectsById
        } else {
            objectsById.mapValues { (id, obj) -> space.positions[id]?.let { obj.copy(location = it) } ?: obj }
        }
        val findings = resolveFindings(dataset.optJSONArray("findings"), positionedObjectsById, collectionsById)

        val context = dataset.optJSONObject("context")
        val selectedObjectId = context?.optJSONObject("focus")?.optString("object_id").orEmpty()
            .takeIf { positionedObjectsById.containsKey(it) } ?: ""
        val status = readStatus(context?.optJSONObject("status"))
        val theme = readTheme(context?.optJSONObject("theme"))
        val content = context?.optJSONObject("content")
        val findContent = readFindContent(content?.optJSONObject("find"))
        val objectContent = readObjectContent(content?.optJSONObject("object"))
        val formContent = readFormContent(content?.optJSONObject("form"))
        // context.thread_id (dev.elonn canonical/thread.md, world.elonn's WorldService::withThreadId):
        // always present on a response -- the id to continue, or "" when world.clear ended the
        // Thread. Never fabricated client-side; just echoed back verbatim on the next Call.
        val threadId = context?.optString("thread_id").orEmpty()

        return RuntimeState(
            datasetId = dataset.optString("id"),
            threadId = threadId,
            objectsById = positionedObjectsById,
            collectionsById = collectionsById,
            actionsById = actionsById,
            resourcesById = resourcesById,
            space = space,
            carry = carry,
            findings = findings,
            selectedObjectId = selectedObjectId,
            status = status,
            theme = theme,
            findContent = findContent,
            objectContent = objectContent,
            formContent = formContent,
        )
    }

    private fun readObjects(items: org.json.JSONArray?, actionsById: MutableMap<String, RuntimeAction>): Map<String, WorldObject> {
        val result = LinkedHashMap<String, WorldObject>()
        for (payload in objects(items)) {
            val id = payload.optString("id")
            if (id.isBlank()) continue
            val content = payload.optJSONObject("content") ?: JSONObject()
            // An Object's Resources are named directly (object.resources, or, on this
            // platform's Datasets, content.resources), each entry a bare id or an inline
            // reference object -- same shape web.elonn.local's dataset-parser.js idsFrom() reads.
            val resourceIds = strings(payload.optJSONArray("resources") ?: content.optJSONArray("resources"))
            result[id] = WorldObject(
                id = id,
                type = payload.optString("type"),
                title = payload.optString("title"),
                summary = payload.optString("summary"),
                content = content,
                resourceIds = resourceIds,
                actionIds = readActionList(payload.optJSONArray("actions"), actionsById).toMutableList(),
                state = readState(payload.optJSONObject("state")),
            )
        }
        return result
    }

    private fun readCollections(items: org.json.JSONArray?): Map<String, WorldCollection> {
        val result = LinkedHashMap<String, WorldCollection>()
        for (payload in objects(items)) {
            val id = payload.optString("id")
            if (id.isBlank()) continue
            // A Collection's items list is top-level, not under content (see
            // world.elonn's DatasetValidator) -- reading content.items only
            // silently drops every Social list/search/feed/roster collection.
            val content = payload.optJSONObject("content")
            val itemsArray = payload.optJSONArray("items") ?: content?.optJSONArray("items")
            result[id] = WorldCollection(
                id = id,
                type = payload.optString("type"),
                title = payload.optString("title"),
                summary = payload.optString("summary"),
                itemIds = strings(itemsArray),
            )
        }
        return result
    }

    /**
     * An Object's own contained Actions (dev.elonn canonical/action.md, Containment): parsed
     * directly off the Object's own `actions` array -- never a separate Dataset-level list
     * matched to its subject by a `target` id. Each parsed RuntimeAction is also recorded into
     * the shared [actionsById] map so [WorldObject.actionIds] can still resolve through
     * [RuntimeState.actionsById], mirroring web.elonn.local's dataset-parser.js parseActionList().
     */
    private fun readActionList(items: org.json.JSONArray?, actionsById: MutableMap<String, RuntimeAction>): List<String> {
        val ids = mutableListOf<String>()
        for (payload in objects(items)) {
            val id = payload.optString("id")
            if (id.isBlank()) continue
            val content = payload.optJSONObject("content") ?: JSONObject()
            val availability = payload.optJSONObject("availability")
            actionsById[id] = RuntimeAction(
                id = id,
                type = payload.optString("type"),
                // optString(key, fallback) only falls back for an absent/null key -- World
                // sending content.label present but "" would slip through un-defaulted
                // (org.json's optString(name, fallback) only checks JSONObject.NULL/absent, not
                // an explicit empty string). .ifBlank{} catches both, matching web.elonn.local's
                // common.text() and unity.elonn.app's Text() (fixed the same way after this
                // exact gap let an Action's own .Type leak onto a button there). Full chain
                // mirrors dataset-parser.js's parseActionList() exactly: content.label ||
                // content.name || action.label || action.name, "Action" only as the true last
                // resort -- a Service that hasn't folded onto content yet (a flat, unnested
                // label/name straight on the action) still reads correctly here.
                label = content.optString("label")
                    .ifBlank { content.optString("name") }
                    .ifBlank { payload.optString("label") }
                    .ifBlank { payload.optString("name") }
                    .ifBlank { "Action" },
                // content.submit_label (nested, canonical {id,type,content} shape) or a flat
                // submit_label on the action itself -- mirrors web.elonn.local's dataset-parser.js
                // (content.submit_label || action.submit_label). Distinct from label: a form's
                // heading can read one thing ("Edit profile") while its submit button reads
                // another ("Save") -- Messages' own dashboard entrypoints don't declare one, so
                // this is blank for them and formSubmitLabel falls back to label ("Inbox").
                submitLabel = content.optString("submit_label").ifBlank { payload.optString("submit_label") },
                // action.json: operation_invocation is a flat, top-level field on the Action --
                // there is no content wrapper in the canonical shape. content.operation_invocation
                // only ever existed for a Service still folding onto content; reading the
                // canonical field first (falling back to content's) means a correctly-shaped
                // canonical Action is never silently treated as non-dispatchable.
                operationInvocation = payload.optJSONObject("operation_invocation")
                    ?: content.optJSONObject("operation_invocation"),
                enabled = availability == null || availability.optString("state") == "enabled",
                reason = availability?.optString("reason").orEmpty(),
            )
            ids.add(id)
        }
        return ids
    }

    // resource.md: a Resource is never a loose URL field -- `source` is read
    // from content.href/url/source (dataset-parser.js's own precedence),
    // `kind` classifies it, and only kind=="embed" is ever executable.
    private fun readResources(items: org.json.JSONArray?): Map<String, WorldResource> {
        val result = LinkedHashMap<String, WorldResource>()
        for (payload in objects(items)) {
            val id = payload.optString("id")
            if (id.isBlank()) continue
            val content = payload.optJSONObject("content") ?: JSONObject()
            val source = content.optString("href").ifBlank { content.optString("url") }.ifBlank { content.optString("source") }
            val kind = content.optString("kind").ifBlank { payload.optString("type") }.ifBlank { "resource" }
            result[id] = WorldResource(
                id = id,
                kind = kind,
                source = source,
                label = content.optString("label").ifBlank { content.optString("name") }.ifBlank { id },
                content = content,
            )
        }
        return result
    }

    private fun readPlacements(items: org.json.JSONArray?): List<WorldPlacement> {
        val result = mutableListOf<WorldPlacement>()
        for (payload in objects(items)) {
            val type = payload.optString("type")
            if (type != "carry" && type != "space") continue
            val content = payload.optJSONObject("content") ?: JSONObject()
            result.add(
                WorldPlacement(
                    type = type,
                    objectId = content.optString("object"),
                    position = readPosition(content.optJSONObject("position")),
                )
            )
        }
        return result
    }

    /**
     * A Placement's content.position (dev.elonn canonical/placement.md, Space position): a
     * closed, extensible vocabulary on `type` -- only `geographic` is defined, requiring both
     * `latitude` and `longitude`. Anything else (wrong type, either coordinate missing) is not a
     * position at all; this Runtime does not validate range/finiteness itself -- World already
     * rejects an invalid position before this is ever sent.
     */
    private fun readPosition(position: JSONObject?): Pair<Double, Double>? {
        if (position == null || position.optString("type") != "geographic") return null
        if (!position.has("latitude") || !position.has("longitude")) return null
        return position.optDouble("latitude") to position.optDouble("longitude")
    }

    // An Object's own `state` (object.md, Structure): depth/history/subject/region/members,
    // present once World has opened this Object on Carry.
    private fun readState(state: JSONObject?): NavigationEntry? {
        if (state == null) return null
        val history = state.optJSONArray("history")
        return NavigationEntry(
            depth = state.optInt("depth", 0).coerceAtLeast(0),
            hasHistory = history != null && history.length() > 0,
            subject = state.optString("subject"),
            region = state.optString("region"),
            members = strings(state.optJSONArray("members")),
        )
    }

    private fun readStatus(status: JSONObject?): DatasetStatus {
        if (status == null) return DatasetStatus("ok", "")
        val severity = status.optString("severity").ifBlank { "ok" }.let {
            if (it == "ok" || it == "notice" || it == "error") it else "error"
        }
        return DatasetStatus(severity, status.optString("message"))
    }

    private fun resolveZone(
        placementType: String,
        placements: List<WorldPlacement>,
        objectsById: Map<String, WorldObject>,
    ): ZoneState {
        val objectIds = LinkedHashSet<String>()
        val positions = LinkedHashMap<String, Pair<Double, Double>>()
        for (placement in placements) {
            if (placement.type != placementType) continue
            if (placement.objectId.isNotBlank() && objectsById.containsKey(placement.objectId)) {
                objectIds.add(placement.objectId)
                if (placement.position != null) {
                    positions[placement.objectId] = placement.position
                }
            }
        }
        return ZoneState(objectIds.toList(), positions)
    }

    private fun resolveFindings(
        entries: org.json.JSONArray?,
        objectsById: Map<String, WorldObject>,
        collectionsById: Map<String, WorldCollection>,
    ): List<FindingEntry> {
        val result = mutableListOf<FindingEntry>()
        val seenObjects = HashSet<String>()
        val seenCollections = HashSet<String>()
        for (entry in objects(entries)) {
            val content = entry.optJSONObject("content") ?: continue
            val collectionId = content.optString("collection")
            val objectId = content.optString("object")
            if (collectionId.isNotBlank() && collectionsById.containsKey(collectionId) && seenCollections.add(collectionId)) {
                result.add(FindingEntry("collection", collectionId))
            } else if (objectId.isNotBlank() && objectsById.containsKey(objectId) && seenObjects.add(objectId)) {
                result.add(FindingEntry("object", objectId))
            }
        }
        return result
    }

    private fun objects(array: org.json.JSONArray?): List<JSONObject> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { array.opt(it) as? JSONObject }
    }

    // An id-list field's own entries are a bare id string on some Datasets, and an inline
    // reference object ({id, object_id, resource, ...}) on others (confirmed live: a Messages
    // oEmbed video Object's own `resources` carries [{"id": "resource:oembed:...:embed"}], not a
    // bare string) -- mirrors web.elonn.local's dataset-parser.js idsFrom() precedence exactly.
    // Stringifying an object entry directly (the previous code) produced its raw JSON text, which
    // never matches a real id in resourcesById/objectsById -- a real, confirmed bug, not a
    // defensive-only concern.
    private fun strings(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            when (val entry = array.opt(index)) {
                is String -> entry.takeIf { it.isNotBlank() }
                is JSONObject -> listOf("object_id", "object", "id", "resource_id", "resource")
                    .firstNotNullOfOrNull { key -> entry.optString(key).takeIf { it.isNotBlank() } }
                else -> entry?.toString()?.takeIf { it.isNotBlank() }
            }
        }
    }
}
