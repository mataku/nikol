package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class LensMessagesTest {
  @Test
  fun anEventCarriesItsNameAndPayload() {
    assertEquals(
      """{"event":{"name":"select","payload":{"id":"view","item":"list"}}}""",
      lensEvent("select", "id" to JsonPrimitive("view"), "item" to JsonPrimitive("list")),
    )
  }

  @Test
  fun quotesInAnIdStayInsideTheString() {
    assertEquals(
      """{"event":{"name":"click","payload":{"id":"a\"b"}}}""",
      lensEvent("click", "id" to JsonPrimitive("a\"b")),
    )
  }

  @Test
  fun aMessageKeepsWhatItHeldWhenItAsksForTheTreeAgain() {
    assertEquals("""{"again":true,"state":{"focused":true}}""", lensAgain("""{"state":{"focused":true}}"""))
    assertEquals("""{"again":true,"event":{"name":"click","payload":{"id":"a"}}}""", lensAgain(lensEvent("click", "id" to JsonPrimitive("a"))))
  }

  @Test
  fun anEmptyMessageAsksForTheTreeAgain() {
    assertEquals("""{"again":true}""", lensAgain("{}"))
    assertEquals("""{"again":true}""", lensAgain(" { } "))
  }
}
