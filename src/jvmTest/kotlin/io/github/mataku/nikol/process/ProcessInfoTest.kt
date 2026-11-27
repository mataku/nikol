package io.github.mataku.nikol.process

import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProcessInfoTest {
  private val directory = Files.createTempDirectory("nikol-proc").toFile().canonicalFile
  private var child: Process? = null

  @AfterTest
  fun cleanUp() {
    child?.destroyForcibly()?.waitFor()
    directory.deleteRecursively()
  }

  private fun startSleep(): Process = ProcessBuilder("/bin/sleep", "30").directory(directory).start().also { child = it }

  @Test
  fun readsTheWorkingDirectoryOfAChild() {
    val process = startSleep()
    assertEquals(directory.path, ProcessInfo.directory(process.pid().toInt()))
  }

  @Test
  fun followsAShellThatChangesDirectory() {
    val inner = File(directory, "inner").apply { mkdir() }
    val process = ProcessBuilder("/bin/sh", "-c", "cd inner && echo ready && sleep 30").directory(directory).start().also { child = it }
    process.inputStream.bufferedReader().readLine()
    assertEquals(inner.path, ProcessInfo.directory(process.pid().toInt()))
  }

  @Test
  fun readsTheStartTimeOfAChild() {
    val before = System.currentTimeMillis()
    val process = startSleep()
    val started = ProcessInfo.startMillis(process.pid().toInt())!!
    assertTrue(abs(started - before) < 2000, "started at $started, expected near $before")
  }

  @Test
  fun aProcessThatIsGoneHasNothing() {
    val process = startSleep()
    val pid = process.pid().toInt()
    process.destroyForcibly().waitFor()
    assertNull(ProcessInfo.directory(pid))
    assertNull(ProcessInfo.startMillis(pid))
  }

  @Test
  fun readsOnlyTheNamedVariablesOfAChild() {
    val builder = ProcessBuilder("/bin/sleep", "30").directory(directory)
    builder.environment()["CLAUDE_CONFIG_DIR"] = "/Users/me/work-claude"
    builder.environment()["NIKOL_SECRET"] = "secret"
    val process = builder.start().also { child = it }
    assertEquals(mapOf("CLAUDE_CONFIG_DIR" to "/Users/me/work-claude"), ProcessInfo.environment(process.pid().toInt(), setOf("CLAUDE_CONFIG_DIR")))
  }

  @Test
  fun aProcessOfAnotherUserHasNoEnvironment() {
    assertNull(ProcessInfo.environment(1, setOf("PATH")))
  }

  @Test
  fun aProcessOfAnotherUserHasNoDirectory() {
    assertNull(ProcessInfo.directory(1))
  }
}
