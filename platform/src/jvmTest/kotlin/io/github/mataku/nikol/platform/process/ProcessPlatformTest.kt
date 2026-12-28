package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.checkOk
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.math.abs
import kotlin.test.AfterTest
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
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
  fun readsTheNameOfAChild() {
    assertEquals("sleep", platform.name(startSleep().pid().toInt()))
  }

  @Test
  fun aStartTimeReadsTheSameEachTime() {
    val pid = startSleep().pid().toInt()
    assertEquals(platform.startMillis(pid), platform.startMillis(pid))
  }

  // In a session of its own, with nothing but its standard descriptors: PtyProcess and TerminalServerClient start programs this way.
  @Test
  fun aSpawnedProgramGetsNoneOfOurDescriptors(): Unit = Arena.ofConfined().use { arena ->
    val held = Libc.open.invoke(arena.allocateFrom("/dev/null"), 0) as Int
    val output = File(directory, "out")
    val actions = arena.allocate(platform.spawnActionsSize, 8)
    val attributes = arena.allocate(platform.spawnAttributesSize, 8)
    checkOk(Libc.actionsInit.invoke(actions) as Int, "file_actions_init")
    checkOk(Libc.attrInit.invoke(attributes) as Int, "spawnattr_init")
    try {
      checkOk(Libc.actionsAddOpen.invoke(actions, 0, arena.allocateFrom("/dev/null"), Libc.O_RDWR, 0.toShort()) as Int, "addopen")
      checkOk(Libc.actionsAddDup2.invoke(actions, 0, 1) as Int, "adddup2")
      checkOk(Libc.actionsAddDup2.invoke(actions, 0, 2) as Int, "adddup2")
      platform.closeOthers(actions, 0..2)
      checkOk(Libc.attrSetFlags.invoke(attributes, platform.spawnFlags.toShort()) as Int, "setflags")
      checkOk(Libc.attrSetSigdefault.invoke(attributes, arena.allocate(platform.signalSetSize, 8).fill(-1)) as Int, "setsigdefault")
      checkOk(Libc.attrSetSigmask.invoke(attributes, arena.allocate(platform.signalSetSize, 8)) as Int, "setsigmask")
      val script = "[ -e /dev/fd/$held ] && echo open > '$output' || echo closed > '$output'"
      val argv = arena.allocate(ADDRESS, 4)
      listOf("/bin/sh", "-c", script).forEachIndexed { index, value -> argv.setAtIndex(ADDRESS, index.toLong(), arena.allocateFrom(value)) }
      val pid = arena.allocate(JAVA_INT)
      checkOk(Libc.spawn.invoke(pid, arena.allocateFrom("/bin/sh"), actions, attributes, argv, arena.allocate(ADDRESS, 1)) as Int, "posix_spawn")
      Libc.waitpid.invoke(pid.get(JAVA_INT, 0), arena.allocate(JAVA_INT), 0) as Int
    } finally {
      Libc.actionsDestroy.invoke(actions) as Int
      Libc.attrDestroy.invoke(attributes) as Int
      Libc.close.invoke(held) as Int
    }
    assertEquals("closed", output.readText().trim())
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
  @EnabledOnOs(OS.MAC, disabledReason = "the tests of a Linux container may run as root, which can read any process")
  fun aProcessOfAnotherUserHasNoDirectory() {
    assertNull(platform.directory(1))
  }
}
