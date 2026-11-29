package io.github.mataku.nikol.control

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CliLinkTest {
  @Test
  fun theCommandLinksTheOneInsideTheRunningApp() {
    assertEquals(
      "ln -sf '/Applications/nikol.app/Contents/app/resources/nikol' ~/.local/bin/nikol",
      macLinkCommand("/Applications/nikol.app/Contents/app/resources/"),
    )
  }

  @Test
  fun aFolderWithSpacesOrQuotesIsQuotedForTheShell() {
    assertEquals("ln -sf '/Users/me/My Apps/it'\\''s/nikol' ~/.local/bin/nikol", macLinkCommand("/Users/me/My Apps/it's"))
  }

  @Test
  fun anAppNotStartedFromItsBundleHasNoCommand() {
    assertNull(macLinkCommand(null))
    assertNull(macLinkCommand(""))
  }
}
