package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class LensStateTest {
  // The guide lists every field with its value for "none", so a lens may test `tab.startedBy === null` rather than guard against a missing field.
  @Test
  fun aFieldAtItsDefaultIsStillSent() {
    val agent = LensAgent("claude-code", "Fix", "idle", unread = false, message = "")
    val tab = LensTab(1, "fish", "/src", active = true, agents = listOf(agent), session = null)
    val json = Json.parseToJsonElement(lensStateJson(LensState(listOf(LensWorkspace(1, "nikol", true, listOf(tab))), focused = true))).jsonObject
    val sent = json["workspaces"]!!.jsonArray[0].jsonObject["tabs"]!!.jsonArray[0].jsonObject

    assertEquals(emptySet(), setOf("group", "shown", "place", "branch", "startedBy", "idleWorkers", "app") - sent.keys)
    assertEquals(emptySet(), setOf("since", "children") - sent["agents"]!!.jsonArray[0].jsonObject.keys)
    assertEquals("""{"layout":"split"}""", (json["sidebar"] as JsonObject).toString())
  }

  @Test
  fun aKeyWithoutAnIdLeavesItOut() {
    val json = lensStateJson(LensState(emptyList(), focused = true, keys = listOf(LensKey("tab.create", "New tab", null))))
    assertEquals(false, json.contains("\"id\""))
  }
}
