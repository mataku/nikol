package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.runtime.LensLog
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AppLensesTest {
  private val root = Files.createTempDirectory("nikol-app-lenses")

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  private fun stateThreads(): List<Thread> = Thread.getAllStackTraces().keys.filter { it.name.startsWith("nikol-lens-state") }

  // The thread that builds the lenses' state would otherwise run on after close, with every collector on it, for each AppLenses made in a process.
  @Test
  fun closingEndsTheThreadThatBuildsTheLensesState() {
    val before = stateThreads().toSet()
    val folders = LensFolders(root.resolve("lenses").createDirectories(), root.resolve("bundled"), root.resolve("data"))
    val lenses = AppLenses(MutableStateFlow(AppState()), { null }, AgentSessions.NONE, root, LensLog(root.resolve("lenses.log")), {}, folders, execPath = { "/usr/bin:/bin" })
    val started = stateThreads() - before
    assertEquals(1, started.size)
    lenses.close()
    started.single().join(5_000)
    assertEquals(false, started.single().isAlive)
  }
}
