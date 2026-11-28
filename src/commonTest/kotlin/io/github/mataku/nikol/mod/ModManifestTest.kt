package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModManifestTest {
  @Test
  fun fillsWhatTheManifestLeavesOut() {
    assertEquals(ModManifest("timeline", "right", "main.js", enabled = true), modManifest("{}", "timeline"))
  }

  @Test
  fun readsEveryField() {
    assertEquals(
      ModManifest("Timeline", "right", "dist/main.js", enabled = false),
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
    assertEquals("footer", modManifest("""{"slot":"footer"}""", "footer")?.slot)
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
}
