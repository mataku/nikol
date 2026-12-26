package io.github.mataku.nikol.lens.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LensManifestTest {
  @Test
  fun fillsWhatTheManifestLeavesOut() {
    assertEquals(LensManifest("timeline", LensSlot.RIGHT, "main.js", enabled = true), lensManifest("{}", "timeline"))
  }

  @Test
  fun readsEveryField() {
    assertEquals(
      LensManifest("Timeline", LensSlot.RIGHT, "dist/main.js", enabled = false),
      lensManifest("""{"name":"Timeline","slot":"right","main":"dist/main.js","enabled":false}""", "timeline"),
    )
  }

  @Test
  fun refusesAMainOutsideTheLensFolder() {
    assertNull(lensManifest("""{"main":"../other/main.js"}""", "timeline"))
    assertNull(lensManifest("""{"main":"/etc/main.js"}""", "timeline"))
  }

  @Test
  fun aPopupGetsItsSizeWithinBounds() {
    assertEquals(LensPopup(width = 860, maxHeight = 0.7), lensManifest("""{"slot":"popup","popup":{"width":860,"maxHeight":0.7}}""", "c")?.popup)
    assertEquals(LensPopup(width = 1200, maxHeight = 0.2), lensManifest("""{"slot":"popup","popup":{"width":5000,"maxHeight":0.01}}""", "c")?.popup)
    assertEquals(LensPopup(width = 320, maxHeight = 0.9), lensManifest("""{"slot":"popup","popup":{"width":10,"maxHeight":3}}""", "c")?.popup)
    assertEquals(LensPopup(), lensManifest("""{"slot":"popup"}""", "c")?.popup)
    assertEquals(LensPopup(), lensManifest("""{"slot":"popup","popup":{"width":"wide"}}""", "c")?.popup)
  }

  @Test
  fun onlyAPopupHasAPopupSize() {
    assertNull(lensManifest("""{"slot":"right","popup":{"width":860}}""", "c")?.popup)
  }

  @Test
  fun refusesTextThatIsNotAnObject() {
    assertNull(lensManifest("[]", "timeline"))
    assertNull(lensManifest("{", "timeline"))
  }

  @Test
  fun readsTheFooterSlot() {
    assertEquals(LensSlot.FOOTER, lensManifest("""{"slot":"footer"}""", "footer")?.slot)
  }

  @Test
  fun refusesASlotNikolDoesNotHave() {
    assertNull(lensManifest("""{"slot":"left"}""", "inbox"))
  }

  @Test
  fun aSidebarLensMaySetItsLayoutAndHasNoButton() {
    val manifest = lensManifest("""{"slot":"sidebar","sidebar":{"layout":"nested"},"button":{"label":"x"}}""", "sidebar")
    assertEquals(LensSlot.SIDEBAR to "nested", manifest?.slot to manifest?.sidebarLayout)
    assertNull(manifest?.button)
  }

  @Test
  fun aSidebarLayoutNikolDoesNotHaveOrOutsideTheSidebarIsIgnored() {
    assertNull(lensManifest("""{"slot":"sidebar","sidebar":{"layout":"grid"}}""", "sidebar")?.sidebarLayout)
    assertNull(lensManifest("""{"slot":"sidebar"}""", "sidebar")?.sidebarLayout)
    assertNull(lensManifest("""{"slot":"right","sidebar":{"layout":"nested"}}""", "panel")?.sidebarLayout)
  }

  @Test
  fun aPopupOrPanelLensMayAskForAHeaderButton() {
    assertEquals(
      LensButton(icon = "play", label = "Containers", tooltip = "Docker"),
      lensManifest("""{"slot":"popup","button":{"icon":"play","label":"Containers","tooltip":"Docker"}}""", "c")?.button,
    )
    assertEquals(LensButton(label = "Plan"), lensManifest("""{"slot":"right","button":{"label":"Plan"}}""", "t")?.button)
  }

  @Test
  fun aButtonNeedsAKnownIconOrALabelOfTwelveCharacters() {
    assertEquals(null, lensManifest("""{"slot":"popup","button":{"icon":"rocket"}}""", "c")?.button)
    assertEquals(null, lensManifest("""{"slot":"popup","button":{"label":"  "}}""", "c")?.button)
    assertEquals(LensButton(icon = "play"), lensManifest("""{"slot":"popup","button":{"icon":"play","label":"  "}}""", "c")?.button)
    assertEquals("Containersxy", lensManifest("""{"slot":"popup","button":{"label":"Containersxyz"}}""", "c")?.button?.label)
  }

  @Test
  fun aFooterLensHasNoButton() {
    assertEquals(null, lensManifest("""{"slot":"footer","button":{"label":"x"}}""", "f")?.button)
  }

  @Test
  fun aButtonIconMayBeAnSvgFileInsideTheLensFolder() {
    assertEquals(LensButton(icon = "icons/inbox.svg", label = "Inbox"), lensManifest("""{"slot":"popup","button":{"icon":"icons/inbox.svg","label":"Inbox"}}""", "i")?.button)
    assertEquals(null, lensManifest("""{"slot":"popup","button":{"icon":"/tmp/inbox.svg"}}""", "i")?.button)
    assertEquals(null, lensManifest("""{"slot":"popup","button":{"icon":"../other/inbox.svg"}}""", "i")?.button)
  }

  @Test
  fun anSvgButtonCarriesTheFilesTextOrFallsBackToItsLabel() {
    val svg = "<svg/>"
    assertEquals(LensButton(icon = "inbox.svg", label = "Inbox", svg = svg), LensButton(icon = "inbox.svg", label = "Inbox").withSvg { svg.takeIf { _ -> it == "inbox.svg" } })
    assertEquals(LensButton(label = "Inbox"), LensButton(icon = "inbox.svg", label = "Inbox").withSvg { null })
    assertEquals(null, LensButton(icon = "inbox.svg").withSvg { null })
    assertEquals(LensButton(icon = "play"), LensButton(icon = "play").withSvg { error("a built-in icon reads no file") })
  }

  @Test
  fun aSideLensHasAButtonAndAWidth() {
    val manifest = lensManifest("""{"slot":"side","side":{"width":420},"button":{"icon":"inbox.svg","label":"Inbox"}}""", "inbox")
    assertEquals(LensSide(width = 420), manifest?.side)
    assertEquals(LensSide(background = true), lensManifest("""{"slot":"side","side":{"background":true}}""", "s")?.side)
    assertEquals(LensButton(icon = "inbox.svg", label = "Inbox"), manifest?.button)
    assertEquals(LensSide(width = 640), lensManifest("""{"slot":"side","side":{"width":2000}}""", "s")?.side)
    assertEquals(LensSide(), lensManifest("""{"slot":"side"}""", "s")?.side)
    assertEquals(null, lensManifest("""{"slot":"right","side":{"width":420}}""", "s")?.side)
  }

  @Test
  fun aSideLensReadsCloseButtonOnlyAsABoolean() {
    assertEquals(LensSide(closeButton = true), lensManifest("""{"slot":"side","side":{"closeButton":true}}""", "s")?.side)
    assertEquals(LensSide(closeButton = false), lensManifest("""{"slot":"side","side":{"closeButton":false}}""", "s")?.side)
    assertEquals(LensSide(), lensManifest("""{"slot":"side","side":{"closeButton":"false"}}""", "s")?.side)
    assertEquals(LensSide(), lensManifest("""{"slot":"side","side":{"closeButton":1}}""", "s")?.side)
  }

  @Test
  fun aSideLensWithATabBarButtonHidesItsCloseButtonUnlessAsked() {
    assertEquals(false, LensSide().showsCloseButton(hasTabBarButton = true))
    assertEquals(false, LensSide(closeButton = false).showsCloseButton(hasTabBarButton = true))
    assertEquals(true, LensSide(closeButton = true).showsCloseButton(hasTabBarButton = true))
  }

  @Test
  fun aSideLensWithoutATabBarButtonAlwaysShowsItsCloseButton() {
    assertEquals(true, LensSide().showsCloseButton(hasTabBarButton = false))
    assertEquals(true, LensSide(closeButton = false).showsCloseButton(hasTabBarButton = false))
    assertEquals(true, LensSide(closeButton = true).showsCloseButton(hasTabBarButton = false))
  }

  @Test
  fun aSideLensHasAPopupOnlyWhenItsManifestAsks() {
    assertEquals(null, lensManifest("""{"slot":"side"}""", "s")?.popup)
    assertEquals(LensPopup(), lensManifest("""{"slot":"side","popup":{}}""", "s")?.popup)
    assertEquals(LensPopup(width = 800, maxHeight = 0.6), lensManifest("""{"slot":"side","popup":{"width":800,"maxHeight":0.6}}""", "s")?.popup)
    assertEquals(null, lensManifest("""{"slot":"right","popup":{}}""", "s")?.popup)
    assertEquals(LensPopup(), lensManifest("""{"slot":"popup"}""", "s")?.popup)
  }

  @Test
  fun aNameLosesItsInvisibleCharactersAndFallsBackToTheFolderWhenNothingIsLeft() {
    assertEquals("Timeline", lensManifest("""{"name":"Time\u202Eline"}""", "timeline")?.name)
    assertEquals("timeline", lensManifest("""{"name":"\u200B"}""", "timeline")?.name)
  }

  @Test
  fun aFolderNameUsedAsTheNameLosesItsInvisibleCharacters() {
    assertEquals("tiuq", lensManifest("{}", "\u202Etiuq")?.name)
  }

  @Test
  fun aLensWithoutPermissionsMayNeitherRunProgramsNorShowWebPages() {
    assertEquals(LensPermissions(), lensManifest("{}", "t")?.permissions)
    assertEquals(false, lensManifest("{}", "t")?.permissions?.declared)
  }

  @Test
  fun permissionsNameCommandsAndWebPages() {
    val permissions = lensManifest(
      """{"permissions":{"exec":{"ps":{"program":"docker","args":["ps","-a"]},"start":{"program":"docker","args":["start","--","{id}"]}},"webview":true}}""",
      "t",
    )?.permissions
    val commands = mapOf("ps" to LensCommand("docker", listOf("ps", "-a")), "start" to LensCommand("docker", listOf("start", "--", "{id}")))
    assertEquals(LensPermissions(commands = commands, webview = true), permissions)
    assertEquals(true, permissions?.declared)
  }

  @Test
  fun aCommandWithAStarTakesAnyArguments() {
    assertEquals(mapOf("git" to LensCommand("git", null)), lensManifest("""{"permissions":{"exec":{"git":{"program":"git","args":"*"}}}}""", "t")?.permissions?.commands)
  }

  @Test
  fun aCommandWithoutArgsRunsItsProgramAlone() {
    assertEquals(mapOf("date" to LensCommand("date", emptyList())), lensManifest("""{"permissions":{"exec":{"date":{"program":"date"}}}}""", "t")?.permissions?.commands)
  }

  @Test
  fun anArgumentOfOnlyANameInBracesIsAParameter() {
    val command = LensCommand("docker", listOf("ps", "--format", "{{json .}}", "{id}", "x{id}", "{ id }", "{a-b}"))
    assertEquals(setOf("id"), command.params)
  }

  // A malformed declaration allows nothing rather than everything; the lint names what is wrong.
  @Test
  fun aMalformedPermissionAllowsNothing() {
    assertEquals(LensPermissions(), lensManifest("""{"permissions":"all"}""", "t")?.permissions)
    assertEquals(LensPermissions(), lensManifest("""{"permissions":{"exec":"git","webview":"yes"}}""", "t")?.permissions)
    assertEquals(LensPermissions(), lensManifest("""{"permissions":{"exec":["git"]}}""", "t")?.permissions)
  }

  @Test
  fun aMalformedCommandIsLeftOut() {
    val manifest = """{"permissions":{"exec":{
      "ok":{"program":"date"},
      "noProgram":{"args":[]},
      "emptyProgram":{"program":""},
      "hidden":{"program":"sh\u200B"},
      "argsNotStrings":{"program":"git","args":["log",3]},
      "argsOtherText":{"program":"git","args":"all"},
      "notAnObject":"git",
      "bad\u200Bname":{"program":"date"},
      "":{"program":"date"}
    }}}"""
    assertEquals(mapOf("ok" to LensCommand("date", emptyList())), lensManifest(manifest, "t")?.permissions?.commands)
  }

  @Test
  fun aCommandNamesTheFolderItRunsInAsAPathOrAParameter() {
    val manifest = """{"permissions":{"exec":{
      "new":{"program":"git","args":["switch","-c","{name}"],"directory":"{dir}"},
      "fixed":{"program":"git","args":["status"],"directory":"~/src/nikol"},
      "root":{"program":"ls","directory":"/"},
      "any":{"program":"git","args":"*","directory":"~"},
      "anyNamed":{"program":"git","args":"*","directory":"{dir}"},
      "relative":{"program":"ls","directory":"src"},
      "list":{"program":"ls","directory":"{dirs...}"},
      "both":{"program":"ls","args":["{dir...}"],"directory":"{dir}"},
      "hidden":{"program":"ls","directory":"/tmp/a\u200Bb"},
      "notText":{"program":"ls","directory":true}
    }}}"""
    val commands = lensManifest(manifest, "t")?.permissions?.commands.orEmpty()
    assertEquals(setOf("new", "fixed", "root", "any"), commands.keys)
    assertEquals(LensCommand("git", listOf("switch", "-c", "{name}"), "{dir}"), commands["new"])
    assertEquals(setOf("name", "dir"), commands.getValue("new").params)
    assertEquals("dir", commands.getValue("new").directoryParam)
    assertEquals(null, commands.getValue("fixed").directoryParam)
    assertEquals("~", commands.getValue("any").directory)
  }

  @Test
  fun aLensThatOpensFoldersSaysSoAndRunsApartLikeAnyWithPermissions() {
    assertEquals(LensPermissions(directory = true), lensManifest("""{"permissions":{"directory":true}}""", "t")?.permissions)
    assertEquals(true, lensManifest("""{"permissions":{"directory":true}}""", "t")?.permissions?.declared)
    assertEquals(LensPermissions(), lensManifest("""{"permissions":{"directory":"true"}}""", "t")?.permissions)
    assertEquals(false, lensManifest("{}", "t")?.permissions?.directory)
  }

  @Test
  fun aLensNamesABoundedNumberOfCommands() {
    val named = (1..100).joinToString(",") { "\"c$it\":{\"program\":\"date\"}" }
    assertEquals(MAX_EXEC_PERMISSIONS, lensManifest("""{"permissions":{"exec":{$named}}}""", "t")?.permissions?.commands?.size)
  }

  @Test
  fun aCommandHasABoundedNumberOfArguments() {
    val many = (1..100).joinToString(",") { "\"a$it\"" }
    assertEquals(emptyMap(), lensManifest("""{"permissions":{"exec":{"c":{"program":"date","args":[$many]}}}}""", "t")?.permissions?.commands)
  }

  @Test
  fun aParameterInBracesWithDotsTakesAList() {
    val command = lensManifest("""{"permissions":{"exec":{"roots":{"program":"sh","args":["-c","s","{folders...}","{one}"]}}}}""", "t")?.permissions?.commands?.get("roots")
    assertEquals(setOf("folders", "one"), command?.params)
    assertEquals(setOf("folders"), command?.lists)
  }

  @Test
  fun aCommandThatUsesAParameterBothWaysIsLeftOut() {
    assertEquals(LensPermissions(), lensManifest("""{"permissions":{"exec":{"x":{"program":"sh","args":["{a}","{a...}"]}}}}""", "t")?.permissions)
  }
}
