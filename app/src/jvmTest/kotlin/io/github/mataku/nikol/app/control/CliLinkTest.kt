package io.github.mataku.nikol.app.control

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CliLinkTest {
  @Test
  fun theCommandLinksTheOneInsideTheRunningApp() {
    assertEquals(
      "ln -sfn '/Applications/nikol.app/Contents/app/resources/nikol' ~/.local/bin/nikol",
      macLinkCommand("/Applications/nikol.app/Contents/app/resources/"),
    )
  }

  @Test
  fun aFolderWithSpacesOrQuotesIsQuotedForTheShell() {
    assertEquals("ln -sfn '/Users/me/My Apps/it'\\''s/nikol' ~/.local/bin/nikol", macLinkCommand("/Users/me/My Apps/it's"))
  }

  @Test
  fun anAppMacOSRunsFromARandomCopyOrAPathFishWouldMisreadHasNoCommand() {
    assertNull(macLinkCommand("/private/var/folders/x/AppTranslocation/ABC/d/nikol.app/Contents/app/resources"))
    assertNull(macLinkCommand("/Users/me/a\\'b/nikol.app/Contents/app/resources"))
    assertNull(macLinkCommand("/Users/me/a\nb"))
  }

  @Test
  fun anAppNotStartedFromItsBundleHasNoCommand() {
    assertNull(macLinkCommand(null))
    assertNull(macLinkCommand(""))
  }
}
