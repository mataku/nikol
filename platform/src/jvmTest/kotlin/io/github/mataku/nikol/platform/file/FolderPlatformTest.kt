package io.github.mataku.nikol.platform.file

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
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

  @OptIn(ExperimentalPathApi::class)
  @Test
  fun aLinkThatLeadsToAnAutomountedRootIsFoundWithoutFollowingIt() {
    val folder = Files.createTempDirectory("nikol-automount").toRealPath()
    try {
      Files.createSymbolicLink(folder.resolve("far"), Path.of("/net/server/share"))
      Files.createSymbolicLink(folder.resolve("near"), Path.of("far"))
      Files.createSymbolicLink(folder.resolve("loop"), Path.of("loop"))
      Files.createDirectory(folder.resolve("inner"))
      for (path in listOf("$folder/far/HEAD", "$folder/near", "$folder/inner/../far", "/net/server/x", "/.nofollow/net/server")) assertTrue(reachesAutomounted(path), path)
      for (path in listOf("$folder/inner/HEAD", "$folder/none/HEAD", "$folder/loop/HEAD", "/")) assertFalse(reachesAutomounted(path), path)
    } finally {
      // Not File.deleteRecursively, which goes through links and deletes what they lead to.
      folder.deleteRecursively()
    }
  }
}
