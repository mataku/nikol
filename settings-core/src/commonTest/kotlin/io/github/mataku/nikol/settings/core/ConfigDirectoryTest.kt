package io.github.mataku.nikol.settings.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ConfigDirectoryTest {
  @Test
  fun usesXdgConfigHomeWhenItIsAnAbsolutePath() {
    assertEquals("/Users/me/conf/nikol", configDirectory("/Users/me/conf", "/Users/me"))
    assertEquals("/Users/me/conf/nikol", configDirectory("/Users/me/conf/", "/Users/me"))
  }

  @Test
  fun fallsBackToDotConfigWithoutXdgConfigHome() {
    assertEquals("/Users/me/.config/nikol", configDirectory(null, "/Users/me"))
    assertEquals("/Users/me/.config/nikol", configDirectory("", "/Users/me"))
  }

  // The XDG Base Directory specification says a relative path is invalid and must be ignored.
  @Test
  fun ignoresARelativeXdgConfigHome() {
    assertEquals("/Users/me/.config/nikol", configDirectory("conf", "/Users/me"))
  }
}
