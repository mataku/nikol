package io.github.mataku.nikol.ui.core.mac

import javax.swing.plaf.basic.BasicHTML
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MacMenuBarTest {
  @Test
  fun aWorkspaceNameIsNeverReadAsMarkup() {
    assertFalse(BasicHTML.isHTMLString(menuText("<html><b>repo</b>")))
    assertFalse(BasicHTML.isHTMLString(menuText("<HTML>repo")))
    assertEquals("nikol", menuText("nikol"))
  }
}
