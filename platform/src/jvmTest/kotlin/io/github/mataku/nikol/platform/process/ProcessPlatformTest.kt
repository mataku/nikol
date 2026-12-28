package io.github.mataku.nikol.platform.process

import java.io.File
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProcessPlatformTest {
  private val directory = Files.createTempDirectory("nikol-proc").toFile().canonicalFile
  private var child: Process? = null
  private val platform = ProcessPlatform.current

  @AfterTest
  fun cleanUp() {
    child?.destroyForcibly()?.waitFor()
    directory.toPath().deleteRecursively()
  }

  private fun startSleep(): Process = ProcessBuilder("/bin/sleep", "30").directory(directory).start().also { child = it }

  @Test
  fun readsTheWorkingDirectoryOfAChild() {
    val process = startSleep()
    assertEquals(directory.path, platform.directory(process.pid().toInt()))
  }

  @Test
  fun followsAShellThatChangesDirectory() {
    val inner = File(directory, "inner").apply { mkdir() }
    val process = ProcessBuilder("/bin/sh", "-c", "cd inner && echo ready && sleep 30").directory(directory).start().also { child = it }
    process.inputStream.bufferedReader().readLine()
    assertEquals(inner.path, platform.directory(process.pid().toInt()))
  }

  @Test
  fun readsTheStartTimeOfAChild() {
    val before = System.currentTimeMillis()
    val process = startSleep()
    val started = platform.startMillis(process.pid().toInt())!!
    assertTrue(abs(started - before) < 2000, "started at $started, expected near $before")
  }

  @Test
  fun readsTheParentOfAChild() {
    val process = startSleep()
    assertEquals(ProcessHandle.current().pid().toInt(), platform.parent(process.pid().toInt()))
  }

  @Test
  fun aProcessThatIsGoneHasNothing() {
    val process = startSleep()
    val pid = process.pid().toInt()
    process.destroyForcibly().waitFor()
    assertNull(platform.directory(pid))
    assertNull(platform.startMillis(pid))
    assertNull(platform.parent(pid))
  }

  @Test
  fun aProcessOfAnotherUserHasNoDirectory() {
    assertNull(platform.directory(1))
  }
}
