package io.github.mataku.nikol.platform.file

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FolderPlatformTest {
  @Test
  fun automountedRootsAreFoundInAnySpelling() {
    for (path in listOf("/net", "/net/server/x", "/NET/server", "//net/server", "/Network/Servers/x", "/System/Volumes/Data/net/server", "/home/me")) {
      assertTrue(isAutomounted(path), path)
    }
  }

  @Test
  fun localFoldersAreNotAutomounted() {
    for (path in listOf("/Volumes/Disk/repo", "/Users/me/network", "/netx", "/")) {
      assertFalse(isAutomounted(path), path)
    }
  }
}
