package io.github.mataku.nikol.mod

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class ModMessagesTest {
  @Test
  fun anEventCarriesItsNameAndPayload() {
    assertEquals(
      """{"event":{"name":"select","payload":{"id":"view","item":"list"}}}""",
      modEvent("select", "id" to JsonPrimitive("view"), "item" to JsonPrimitive("list")),
    )
  }

  @Test
  fun quotesInAnIdStayInsideTheString() {
    assertEquals(
      """{"event":{"name":"click","payload":{"id":"a\"b"}}}""",
      modEvent("click", "id" to JsonPrimitive("a\"b")),
    )
  }
}
