package io.github.mataku.nikol.mod

import java.nio.file.Files
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FolderWatcherTest {
  @Test
  fun onlyEntriesItAcceptsWakeIt() {
    val folder = Files.createTempDirectory("nikol-watch").toRealPath()
    val calls = Semaphore(0)
    FolderWatcher("test-watch", { it.fileName.toString() == "HEAD" }) { calls.release() }.use { watcher ->
      watcher.watch(setOf(folder))

      folder.resolve("index").writeText("written by git status")
      assertFalse(calls.tryAcquire(QUIET_SECONDS, TimeUnit.SECONDS), "a change to index woke the watcher")

      folder.resolve("HEAD").writeText("ref: refs/heads/feature")
      assertTrue(calls.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS), "a change to HEAD did not wake the watcher")
    }
    folder.toFile().deleteRecursively()
  }

  private companion object {
    const val QUIET_SECONDS = 2L
    const val WAIT_SECONDS = 10L
  }
}
