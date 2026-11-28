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
}
