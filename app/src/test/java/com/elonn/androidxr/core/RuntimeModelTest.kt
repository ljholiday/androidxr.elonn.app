package com.elonn.androidxr.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Starting JVM unit test coverage for RuntimeModel.kt's pure-logic parsing (World Dataset
 * conformance remediation, Phase 4c) -- no test infrastructure existed in this repo at all
 * before this. Covers firstImageMediaResource() and the body-node traversal
 * (firstMatchingBodyNode/firstImageMediaNode) it drives, the one platform-wide shared rule
 * for "find the first eligible image media node in content.body" (object.md, Content body;
 * decision.thumbnail_is_a_media_node_not_a_canonical_field_20261024).
 */
class RuntimeModelTest {

    @Test
    fun objectStateIsParsedFromTheObjectsOwnRecord() {
        val obj = JSONObject()
            .put("id", "object:nav")
            .put("type", "test.object")
            .put("title", "")
            .put("name", "")
            .put("summary", "")
            .put("description", "")
            .put("content", JSONObject())
            .put("state", JSONObject().put("depth", 2).put("history", org.json.JSONArray().put(JSONObject())).put("subject", "object:subject").put("region", "footer").put("members", org.json.JSONArray().put("object:m1")))
        val dataset = JSONObject().put("id", "dataset:world:nav")
            .put("objects", org.json.JSONArray().put(obj))
        val state = RuntimeInterpreter.apply(dataset)
        val navState = state.objectsById["object:nav"]?.state
        assertEquals(2, navState?.depth)
        assertEquals(true, navState?.hasHistory)
        assertEquals("object:subject", navState?.subject)
        assertEquals("footer", navState?.region)
        assertEquals(listOf("object:m1"), navState?.members)
    }

    @Test
    fun objectWithNoStateParsesAsNull() {
        val obj = JSONObject()
            .put("id", "object:no-nav")
            .put("type", "test.object")
            .put("title", "")
            .put("name", "")
            .put("summary", "")
            .put("description", "")
            .put("content", JSONObject())
        val dataset = JSONObject().put("id", "dataset:world:no-nav")
            .put("objects", org.json.JSONArray().put(obj))
        val state = RuntimeInterpreter.apply(dataset)
        assertNull(state.objectsById["object:no-nav"]?.state)
    }

    @Test
    fun canonicalTextNeverFallsBackToSiblingOrNestedFields() {
        for (title in listOf("Canonical heading", "")) {
            val obj = JSONObject()
                .put("id", "object:text")
                .put("type", "test.object")
                .put("title", title)
                .put("name", "Independent name")
                .put("summary", "")
                .put("description", "Independent description")
                .put("content", JSONObject().put("title", "Nested heading").put("summary", "Nested summary"))
            val dataset = JSONObject().put("id", "dataset:world:text")
                .put("objects", org.json.JSONArray().put(obj))
            val state = RuntimeInterpreter.apply(dataset)
            assertEquals(title, state.objectsById["object:text"]?.title)
            assertEquals("", state.objectsById["object:text"]?.summary)
        }
    }

    private fun objectWithBody(bodyJson: String): WorldObject = WorldObject(
        id = "object:test",
        type = "test.object",
        title = "",
        summary = "",
        content = JSONObject("""{"body": $bodyJson}"""),
    )

    private fun stateWithResources(vararg resources: WorldResource): RuntimeState =
        RuntimeState.Empty.copy(resourcesById = resources.associateBy { it.id })

    @Test
    fun resolvesADirectTopLevelImageMediaNode() {
        val obj = objectWithBody("""[{"node": "media", "kind": "image", "resource_or_object_ref": "resource:thumb:1"}]""")
        val state = stateWithResources(WorldResource(id = "resource:thumb:1", kind = "image", source = "https://img.example.com/a.jpg", label = ""))

        val resource = firstImageMediaResource(obj, state)

        assertEquals("https://img.example.com/a.jpg", resource?.source)
    }

    @Test
    fun skipsALeadingTextNodeAndFindsTheImageMediaNodeAfterIt() {
        val obj = objectWithBody(
            """[
                {"node": "paragraph", "text": "Some text before the image."},
                {"node": "media", "kind": "image", "resource_or_object_ref": "resource:thumb:1"}
            ]"""
        )
        val state = stateWithResources(WorldResource(id = "resource:thumb:1", kind = "image", source = "https://img.example.com/a.jpg", label = ""))

        assertEquals("https://img.example.com/a.jpg", firstImageMediaResource(obj, state)?.source)
    }

    @Test
    fun recursesIntoASectionNodeToFindAnImageMediaNode() {
        val obj = objectWithBody(
            """[{"node": "section", "kind": "gallery", "content": [
                {"node": "media", "kind": "image", "resource_or_object_ref": "resource:thumb:1"}
            ]}]"""
        )
        val state = stateWithResources(WorldResource(id = "resource:thumb:1", kind = "image", source = "https://img.example.com/section.jpg", label = ""))

        assertEquals("https://img.example.com/section.jpg", firstImageMediaResource(obj, state)?.source)
    }

    @Test
    fun recursesIntoAGroupNodeToFindAnImageMediaNode() {
        val obj = objectWithBody(
            """[{"node": "group", "content": [
                {"node": "media", "kind": "image", "resource_or_object_ref": "resource:thumb:1"}
            ]}]"""
        )
        val state = stateWithResources(WorldResource(id = "resource:thumb:1", kind = "image", source = "https://img.example.com/group.jpg", label = ""))

        assertEquals("https://img.example.com/group.jpg", firstImageMediaResource(obj, state)?.source)
    }

    @Test
    fun recursesIntoAListItemsOwnContentToFindAnImageMediaNode() {
        val obj = objectWithBody(
            """[{"node": "list", "ordered": false, "items": [
                {"content": [{"node": "paragraph", "text": "item one"}]},
                {"content": [{"node": "media", "kind": "image", "resource_or_object_ref": "resource:thumb:1"}]}
            ]}]"""
        )
        val state = stateWithResources(WorldResource(id = "resource:thumb:1", kind = "image", source = "https://img.example.com/list.jpg", label = ""))

        assertEquals("https://img.example.com/list.jpg", firstImageMediaResource(obj, state)?.source)
    }

    @Test
    fun ignoresANonImageMediaNodeLikeAnEmbed() {
        val obj = objectWithBody("""[{"node": "media", "kind": "embed", "resource_or_object_ref": "resource:embed:1"}]""")
        val state = stateWithResources(WorldResource(id = "resource:embed:1", kind = "embed", source = "https://embed.example.com/1", label = ""))

        assertNull(firstImageMediaResource(obj, state))
    }

    @Test
    fun compactBodyTextPrefersSummaryWhenPresent() {
        val obj = objectWithBody("""[{"node": "paragraph", "text": "Body text"}]""").copy(summary = "A real summary")

        assertEquals("A real summary", compactBodyText(obj))
    }

    @Test
    fun compactBodyTextFallsBackToFirstBodyTextWhenSummaryIsBlank() {
        // decision.summary_is_descriptive_not_a_content_excerpt_20261024: a conversation
        // message whose Service deliberately leaves summary blank since content.body already
        // IS its only real content -- a compact card's presentation choice, not a derived
        // summary field.
        val obj = objectWithBody("""[{"node": "paragraph", "text": "Hey, are we still on for lunch?"}]""")

        assertEquals("Hey, are we still on for lunch?", compactBodyText(obj))
    }

    @Test
    fun compactBodyTextReturnsBlankWhenNeitherSummaryNorBodyTextExist() {
        val obj = objectWithBody("""[{"node": "media", "kind": "image", "resource_or_object_ref": "resource:1"}]""")

        assertEquals("", compactBodyText(obj))
    }

    @Test
    fun returnsNullWhenContentBodyIsAbsent() {
        val obj = WorldObject(id = "object:test", type = "test.object", title = "", summary = "", content = JSONObject("{}"))

        assertNull(firstImageMediaResource(obj, RuntimeState.Empty))
    }

    @Test
    fun returnsNullWhenTheReferencedResourceIsNotInTheDataset() {
        val obj = objectWithBody("""[{"node": "media", "kind": "image", "resource_or_object_ref": "resource:missing:1"}]""")

        assertNull(firstImageMediaResource(obj, RuntimeState.Empty))
    }

    @Test
    fun actionLabelFallsBackToActionWhenWorldSendsAnExplicitEmptyString() {
        // optString(key, fallback) only falls back for an absent/null key -- an explicit ""
        // (present but empty) slipped through un-defaulted until this was changed to
        // .ifBlank{}, matching web.elonn.local's common.text() and the identical fix made to
        // unity.elonn.app's Text() after this exact gap let an Action's own .type leak onto a
        // button there.
        val dataset = JSONObject(
            """{
                "id": "dataset:world:1", "type": "world",
                "objects": [{"id": "object:1", "type": "test.object", "actions": [
                    {"id": "action:1", "type": "operation_invocation",
                     "content": {"label": ""}}
                ]}],
                "collections": [], "relationships": [], "resources": [], "placements": [], "errors": []
            }"""
        )

        val state = RuntimeInterpreter.apply(dataset)

        assertEquals("Action", state.actionsById["action:1"]?.label)
    }

    @Test
    fun formSubmitLabelFallsBackToTheActionsOwnLabelWhenNoSubmitLabelIsDeclared() {
        // Every form-type action in a panel (Messages' Inbox, Search, Filtered threads, ...)
        // shares one ActionForm() composable -- it used to hardcode "Submit" regardless of the
        // real action, matching none of them. Mirrors web.elonn.local's operationForm():
        // submit.textContent = common.text(action.submitLabel, action.label).
        val dataset = JSONObject(
            """{
                "id": "dataset:world:1", "type": "world",
                "objects": [{"id": "object:1", "type": "test.object", "actions": [
                    {"id": "action:1", "type": "invoke_operation",
                     "content": {"label": "Inbox"}}
                ]}],
                "collections": [], "relationships": [], "resources": [], "placements": [], "errors": []
            }"""
        )

        val state = RuntimeInterpreter.apply(dataset)

        assertEquals("", state.actionsById["action:1"]?.submitLabel)
        assertEquals("Inbox", state.actionsById["action:1"]?.formSubmitLabel)
    }

    @Test
    fun formSubmitLabelUsesTheDeclaredSubmitLabelWhenPresent() {
        val dataset = JSONObject(
            """{
                "id": "dataset:world:1", "type": "world",
                "objects": [{"id": "object:1", "type": "test.object", "actions": [
                    {"id": "action:1", "type": "invoke_operation",
                     "content": {"label": "Edit profile", "submit_label": "Save"}}
                ]}],
                "collections": [], "relationships": [], "resources": [], "placements": [], "errors": []
            }"""
        )

        val state = RuntimeInterpreter.apply(dataset)

        assertEquals("Save", state.actionsById["action:1"]?.submitLabel)
        assertEquals("Save", state.actionsById["action:1"]?.formSubmitLabel)
    }

    @Test
    fun resourceIsImageOnlyWhenKindIsImageAndSourceIsPresent() {
        val image = WorldResource(id = "r1", kind = "image", source = "https://img.example.com/a.jpg", label = "")
        val embed = WorldResource(id = "r2", kind = "embed", source = "https://embed.example.com/1", label = "")
        val blankSourceImage = WorldResource(id = "r3", kind = "image", source = "", label = "")

        assert(image.isImage)
        assert(!embed.isImage)
        assert(!blankSourceImage.isImage)
    }

    @Test
    fun resourceIsExternalReferenceOnlyWhenNeitherEmbeddableNorImageNorAudio() {
        val link = WorldResource(id = "r1", kind = "website.link", source = "https://example.com", label = "")
        val embed = WorldResource(id = "r2", kind = "embed", source = "https://embed.example.com/1", label = "")
        val image = WorldResource(id = "r3", kind = "image", source = "https://img.example.com/a.jpg", label = "")
        val audio = WorldResource(id = "r4", kind = "audio", source = "https://storage.elonn.local/resources/r4", label = "")

        assert(link.isExternalReference)
        assert(!embed.isExternalReference)
        assert(!image.isExternalReference)
        assert(!audio.isExternalReference)
    }

    @Test
    fun resourceIsAudioOnlyWhenKindIsAudioAndSourceIsPresent() {
        val audio = WorldResource(id = "r1", kind = "audio", source = "https://storage.elonn.local/resources/r1", label = "")
        val image = WorldResource(id = "r2", kind = "image", source = "https://img.example.com/a.jpg", label = "")
        val blankSourceAudio = WorldResource(id = "r3", kind = "audio", source = "", label = "")

        assert(audio.isAudio)
        assert(!image.isAudio)
        assert(!blankSourceAudio.isAudio)
    }

    @Test
    fun mediaAutoplayRequestedReadsBehaviorAutoplay() {
        val autoplayNode = JSONObject("""{"node": "media", "kind": "audio", "behavior": {"autoplay": true}}""")
        val noBehaviorNode = JSONObject("""{"node": "media", "kind": "audio"}""")
        val autoplayFalseNode = JSONObject("""{"node": "media", "kind": "audio", "behavior": {"autoplay": false}}""")

        assert(mediaAutoplayRequested(autoplayNode))
        assert(!mediaAutoplayRequested(noBehaviorNode))
        assert(!mediaAutoplayRequested(autoplayFalseNode))
    }

    @Test
    fun mediaLoopRequestedReadsBehaviorLoop() {
        val loopNode = JSONObject("""{"node": "media", "kind": "audio", "behavior": {"loop": true}}""")
        val noBehaviorNode = JSONObject("""{"node": "media", "kind": "audio"}""")

        assert(mediaLoopRequested(loopNode))
        assert(!mediaLoopRequested(noBehaviorNode))
    }

    @Test
    fun readFormContentReadsWorldOwnedArrayControlLabels() {
        val form = readFormContent(JSONObject("""{"array_add_label": "Add item", "array_remove_label": "Remove item"}"""))

        assertEquals("Add item", form.arrayAddLabel)
        assertEquals("Remove item", form.arrayRemoveLabel)
    }

    @Test
    fun readFormContentFallsBackGracefullyWhenAbsent() {
        val form = readFormContent(null)

        assertEquals(FormContent.Empty.arrayAddLabel, form.arrayAddLabel)
        assertEquals(FormContent.Empty.arrayRemoveLabel, form.arrayRemoveLabel)
    }

    // -- speechRequestedNodes / presentationLayout / parseCanonicalHexColor (dev.elonn
    // canonical/object.md, Content presentation; Behavior) --------------------------------

    @Test
    fun speechRequestedNodesFindsATopLevelNode() {
        val obj = objectWithBody("""[{"node": "paragraph", "text": "Speak this.", "behavior": {"speech": true}}]""")

        val found = speechRequestedNodes(obj)

        assertEquals(1, found.size)
        assertEquals("Speak this.", found[0].optString("text"))
    }

    @Test
    fun speechRequestedNodesRecursesIntoGroupSectionAndListItems() {
        val obj = objectWithBody(
            """[
                {"node": "section", "kind": "intro", "content": [
                    {"node": "paragraph", "text": "In a section.", "behavior": {"speech": true}}
                ]},
                {"node": "list", "ordered": false, "items": [
                    {"content": [{"node": "paragraph", "text": "In a list item.", "behavior": {"speech": true}}]}
                ]},
                {"node": "paragraph", "text": "Not requested."}
            ]"""
        )

        val found = speechRequestedNodes(obj).map { it.optString("text") }

        assertEquals(listOf("In a section.", "In a list item."), found)
    }

    @Test
    fun speechRequestedNodesIgnoresABlankTextNodeEvenIfRequested() {
        val obj = objectWithBody("""[{"node": "paragraph", "text": "", "behavior": {"speech": true}}]""")

        assertEquals(0, speechRequestedNodes(obj).size)
    }

    @Test
    fun presentationLayoutReadsTheDeclaredValue() {
        val node = JSONObject("""{"node": "group", "presentation": {"layout": "row"}}""")

        assertEquals("row", presentationLayout(node))
    }

    @Test
    fun presentationLayoutIsBlankWhenAbsent() {
        val node = JSONObject("""{"node": "group"}""")

        assertEquals("", presentationLayout(node))
    }

    @Test
    fun parseCanonicalHexColorHandlesAllFourCanonicalLengths() {
        assertEquals(0xFF336699.toInt(), parseCanonicalHexColor("#336699"))
        assertEquals(0x80336699.toInt(), parseCanonicalHexColor("#33669980"))
        // #RGB: each digit doubled, no alpha -- #09C -> #0099CC.
        assertEquals(0xFF0099CC.toInt(), parseCanonicalHexColor("#09C"))
        // #RGBA: each digit doubled, alpha included -- #09C8 -> #0099CC88.
        assertEquals(0x880099CC.toInt(), parseCanonicalHexColor("#09C8"))
    }

    @Test
    fun parseCanonicalHexColorIsNullForAnythingNotWellFormed() {
        assertNull(parseCanonicalHexColor("not-a-color"))
        assertNull(parseCanonicalHexColor("#12345"))
        assertNull(parseCanonicalHexColor("#zzzzzz"))
        assertNull(parseCanonicalHexColor(""))
    }
}
