package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModManifestTest {
  @Test
  fun fillsWhatTheManifestLeavesOut() {
    assertEquals(ModManifest("timeline", ModSlot.RIGHT, "main.js", enabled = true), modManifest("{}", "timeline"))
  }

  @Test
  fun readsEveryField() {
    assertEquals(
      ModManifest("Timeline", ModSlot.RIGHT, "dist/main.js", enabled = false),
      modManifest("""{"name":"Timeline","slot":"right","main":"dist/main.js","enabled":false}""", "timeline"),
    )
  }

  @Test
  fun refusesAMainOutsideTheModsFolder() {
    assertNull(modManifest("""{"main":"../other/main.js"}""", "timeline"))
    assertNull(modManifest("""{"main":"/etc/main.js"}""", "timeline"))
  }

  @Test
  fun aPopupGetsItsSizeWithinBounds() {
    assertEquals(ModPopup(width = 860, maxHeight = 0.7), modManifest("""{"slot":"popup","popup":{"width":860,"maxHeight":0.7}}""", "c")?.popup)
    assertEquals(ModPopup(width = 1200, maxHeight = 0.2), modManifest("""{"slot":"popup","popup":{"width":5000,"maxHeight":0.01}}""", "c")?.popup)
    assertEquals(ModPopup(width = 320, maxHeight = 0.9), modManifest("""{"slot":"popup","popup":{"width":10,"maxHeight":3}}""", "c")?.popup)
    assertEquals(ModPopup(), modManifest("""{"slot":"popup"}""", "c")?.popup)
    assertEquals(ModPopup(), modManifest("""{"slot":"popup","popup":{"width":"wide"}}""", "c")?.popup)
  }

  @Test
  fun onlyAPopupHasAPopupSize() {
    assertNull(modManifest("""{"slot":"right","popup":{"width":860}}""", "c")?.popup)
  }

  @Test
  fun refusesTextThatIsNotAnObject() {
    assertNull(modManifest("[]", "timeline"))
    assertNull(modManifest("{", "timeline"))
  }

  @Test
  fun readsTheFooterSlot() {
    assertEquals(ModSlot.FOOTER, modManifest("""{"slot":"footer"}""", "footer")?.slot)
  }

  @Test
  fun refusesASlotNikolDoesNotHave() {
    assertNull(modManifest("""{"slot":"left"}""", "inbox"))
  }

  @Test
  fun onlyTheRightPanelTheFooterAndTheSidebarLoadTheFirstModInNameOrder() {
    assertEquals(setOf(ModSlot.RIGHT, ModSlot.FOOTER, ModSlot.SIDEBAR), ModSlot.entries.filter { it.single }.toSet())
  }

  @Test
  fun aSidebarModMaySetItsLayoutAndHasNoButton() {
    val manifest = modManifest("""{"slot":"sidebar","sidebar":{"layout":"nested"},"button":{"label":"x"}}""", "sidebar")
    assertEquals(ModSlot.SIDEBAR to "nested", manifest?.slot to manifest?.sidebarLayout)
    assertNull(manifest?.button)
  }

  @Test
  fun aSidebarLayoutNikolDoesNotHaveOrOutsideTheSidebarIsIgnored() {
    assertNull(modManifest("""{"slot":"sidebar","sidebar":{"layout":"grid"}}""", "sidebar")?.sidebarLayout)
    assertNull(modManifest("""{"slot":"sidebar"}""", "sidebar")?.sidebarLayout)
    assertNull(modManifest("""{"slot":"right","sidebar":{"layout":"nested"}}""", "panel")?.sidebarLayout)
  }

  @Test
  fun aPopupOrPanelModMayAskForAHeaderButton() {
    assertEquals(
      ModButton(icon = "play", label = "Containers", tooltip = "Docker"),
      modManifest("""{"slot":"popup","button":{"icon":"play","label":"Containers","tooltip":"Docker"}}""", "c")?.button,
    )
    assertEquals(ModButton(label = "Plan"), modManifest("""{"slot":"right","button":{"label":"Plan"}}""", "t")?.button)
  }

  @Test
  fun aButtonNeedsAKnownIconOrALabelOfTwelveCharacters() {
    assertEquals(null, modManifest("""{"slot":"popup","button":{"icon":"rocket"}}""", "c")?.button)
    assertEquals(null, modManifest("""{"slot":"popup","button":{"label":"  "}}""", "c")?.button)
    assertEquals(ModButton(icon = "play"), modManifest("""{"slot":"popup","button":{"icon":"play","label":"  "}}""", "c")?.button)
    assertEquals("Containersxy", modManifest("""{"slot":"popup","button":{"label":"Containersxyz"}}""", "c")?.button?.label)
  }

  @Test
  fun aFooterModHasNoButton() {
    assertEquals(null, modManifest("""{"slot":"footer","button":{"label":"x"}}""", "f")?.button)
  }

  @Test
  fun aButtonIconMayBeAnSvgFileInsideTheModsFolder() {
    assertEquals(ModButton(icon = "icons/inbox.svg", label = "Inbox"), modManifest("""{"slot":"popup","button":{"icon":"icons/inbox.svg","label":"Inbox"}}""", "i")?.button)
    assertEquals(null, modManifest("""{"slot":"popup","button":{"icon":"/tmp/inbox.svg"}}""", "i")?.button)
    assertEquals(null, modManifest("""{"slot":"popup","button":{"icon":"../other/inbox.svg"}}""", "i")?.button)
  }

  @Test
  fun anSvgButtonCarriesTheFilesTextOrFallsBackToItsLabel() {
    val svg = "<svg/>"
    assertEquals(ModButton(icon = "inbox.svg", label = "Inbox", svg = svg), ModButton(icon = "inbox.svg", label = "Inbox").withSvg { svg.takeIf { _ -> it == "inbox.svg" } })
    assertEquals(ModButton(label = "Inbox"), ModButton(icon = "inbox.svg", label = "Inbox").withSvg { null })
    assertEquals(null, ModButton(icon = "inbox.svg").withSvg { null })
    assertEquals(ModButton(icon = "play"), ModButton(icon = "play").withSvg { error("a built-in icon reads no file") })
  }

  @Test
  fun aSideModHasAButtonAndAWidth() {
    val manifest = modManifest("""{"slot":"side","side":{"width":420},"button":{"icon":"inbox.svg","label":"Inbox"}}""", "inbox")
    assertEquals(ModSide(width = 420), manifest?.side)
    assertEquals(ModSide(background = true), modManifest("""{"slot":"side","side":{"background":true}}""", "s")?.side)
    assertEquals(ModButton(icon = "inbox.svg", label = "Inbox"), manifest?.button)
    assertEquals(ModSide(width = 640), modManifest("""{"slot":"side","side":{"width":2000}}""", "s")?.side)
    assertEquals(ModSide(), modManifest("""{"slot":"side"}""", "s")?.side)
    assertEquals(null, modManifest("""{"slot":"right","side":{"width":420}}""", "s")?.side)
  }

  @Test
  fun aSideModHasAPopupOnlyWhenItsManifestAsks() {
    assertEquals(null, modManifest("""{"slot":"side"}""", "s")?.popup)
    assertEquals(ModPopup(), modManifest("""{"slot":"side","popup":{}}""", "s")?.popup)
    assertEquals(ModPopup(width = 800, maxHeight = 0.6), modManifest("""{"slot":"side","popup":{"width":800,"maxHeight":0.6}}""", "s")?.popup)
    assertEquals(null, modManifest("""{"slot":"right","popup":{}}""", "s")?.popup)
    assertEquals(ModPopup(), modManifest("""{"slot":"popup"}""", "s")?.popup)
  }

  @Test
  fun aNameLosesItsInvisibleCharactersAndFallsBackToTheFolderWhenNothingIsLeft() {
    assertEquals("Timeline", modManifest("""{"name":"Time\u202Eline"}""", "timeline")?.name)
    assertEquals("timeline", modManifest("""{"name":"\u200B"}""", "timeline")?.name)
  }
}
