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
  fun refusesTextThatIsNotAnObject() {
    assertNull(modManifest("[]", "timeline"))
    assertNull(modManifest("{", "timeline"))
  }
}
