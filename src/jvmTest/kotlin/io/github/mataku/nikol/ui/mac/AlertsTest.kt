package io.github.mataku.nikol.ui.mac

import io.github.mataku.nikol.ui.ORCHESTRATION_DOCS_URL
import io.github.mataku.nikol.ui.closeQuestion
import io.github.mataku.nikol.ui.pasteQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlertsTest {
  private val asked = ArrayList<AlertQuestion>()
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    onAnswer(false)
  }

  @Test
  fun aLinkAsksWithItsAddressAndOpensNothingWhenCancelled() {
    openLink(ORCHESTRATION_DOCS_URL, alerts)
    assertTrue(ORCHESTRATION_DOCS_URL in asked.single().text)
  }

  @Test
  fun onlyHttpsLinksAreOffered() {
    assertFailsWith<IllegalArgumentException> { openLink("file:///etc/passwd", alerts) }
    assertEquals(emptyList(), asked)
  }

  @Test
  fun closingAndPastingCannotBeConfirmedWithReturn() {
    assertFalse(closeQuestion("claude").returnConfirms)
    assertFalse(pasteQuestion("rm -rf build\n").returnConfirms)
    assertTrue(closeQuestion("claude").destructive)
  }

  @Test
  fun thePastePreviewIsCutAndShowsNoInvisibleCharacters() {
    val text = pasteQuestion((1..20).joinToString("\n") { "line $it‮" } ).text
    assertTrue("line 8" in text)
    assertFalse("line 9" in text)
    assertFalse('‮' in text)
    assertTrue(text.endsWith("…"))
  }
}
