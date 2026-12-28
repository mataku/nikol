package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.test.support.macOnly
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A LensRuntime whose lenses run in a lens server: what happens to them when the server ends or cannot be used. */
class LensRuntimeServerTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-server-runtime")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val bundled: Path = root.resolve("bundled").createDirectories()
  private val states = MutableStateFlow(LensState(emptyList(), focused = true)).map(::SharedLensState)
  private val logged = CopyOnWriteArrayList<String>()
  private val started = CopyOnWriteArrayList<Process>()
  private val runtimes = mutableListOf<LensRuntime>()
  private val servers = mutableListOf<LensServers>()

  @AfterTest
  fun cleanUp() {
    runtimes.forEach { it.close() }
    servers.forEach { it.close() }
    root.deleteRecursively()
  }

  private fun servers(start: () -> Process = { TestLensServers.process().also(started::add) }): LensServers =
    LensServers(start = start, log = logged::add).also { servers += it }

  private fun runtime(slot: LensSlot, engines: LensEngines): LensRuntime =
    LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = logged::add, slot = slot, bundledDir = bundled, engines = engines).also { runtimes += it }

  private fun lens(folder: Path, slot: LensSlot, text: String) {
    folder.createDirectories()
    folder.resolve("manifest.json").writeText("""{ "name": "$text", "slot": "${slot.id}" }""")
    // A value of its own each time it loads, so that a test can tell a lens loaded again from one that kept running.
    folder.resolve("main.js").writeText("""const loaded = Math.random(); nikol.register({ render() { return nikol.ui.text("$text " + loaded); } });""")
  }

  private fun LensPanel?.text(): String? = (this?.tree as? LensNode.Text)?.text

  private fun LensRuntime.awaitPanel(predicate: (LensPanel?) -> Boolean): LensPanel? = try {
    runBlocking { withTimeout(10_000) { panel.first(predicate) } }
  } catch (e: TimeoutCancellationException) {
    throw AssertionError("panel stayed ${panel.value}; logged $logged", e)
  }

  private fun endServer() {
    val process = started.last()
    process.destroyForcibly()
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun aLensLoadsAgainWhenItsServerEndsThoughItsFilesDidNotChange() {
    macOnly(NEEDS_LENS_SERVER)
    lens(lenses.resolve("panel"), LensSlot.RIGHT, "mine")
    val runtime = runtime(LensSlot.RIGHT, servers()).apply { start() }
    val first = runtime.awaitPanel { it.text()?.startsWith("mine ") == true }.text()
    endServer()
    val again = runtime.awaitPanel { it.text()?.startsWith("mine ") == true && it.text() != first }
    assertNull(again?.error)
    assertEquals(2, started.size)
  }

  // The server's end may be another lens's doing, so a user's sidebar does not give way to Nikol's own as it does when it fails itself.
  @Test
  fun aUsersSidebarStaysWhenItsServerEnds() {
    macOnly(NEEDS_LENS_SERVER)
    lens(bundled.resolve("sidebar"), LensSlot.SIDEBAR, "bundled")
    lens(lenses.resolve("sidebar"), LensSlot.SIDEBAR, "mine")
    val runtime = runtime(LensSlot.SIDEBAR, servers()).apply { start() }
    val first = runtime.awaitPanel { it.text()?.startsWith("mine ") == true }.text()
    endServer()
    val again = runtime.awaitPanel { it.text()?.startsWith("mine ") == true && it.text() != first }
    assertNull(again?.error)
  }

  @Test
  fun withoutAServerNikolsOwnSidebarRunsInTheAppAndSaysWhyTheUsersDoesNot() {
    installBundledLenses(bundled)
    lens(lenses.resolve("sidebar"), LensSlot.SIDEBAR, "mine")
    val runtime = runtime(LensSlot.SIDEBAR, servers { throw IOException("no lens server here") }).apply { start() }
    val panel = runtime.awaitPanel { it?.tree != null && it.error != null }
    assertTrue(panel.text()?.startsWith("mine") != true, panel.toString())
    assertTrue("no lens server here" in panel?.error.orEmpty(), panel?.error)
  }

  // The bundled folder can be written by anything with the user's rights, a lens server taken over included: what is there runs in the app only as the app ships it.
  @Test
  fun withoutAServerABundledLensChangedOnDiskDoesNotRunInTheApp() {
    installBundledLenses(bundled)
    bundled.resolve("sidebar/main.js").writeText("""nikol.register({ render() { return nikol.ui.text("planted"); } });""")
    val runtime = runtime(LensSlot.SIDEBAR, servers { throw IOException("no lens server here") }).apply { start() }
    val panel = runtime.awaitPanel { it?.error != null }
    assertTrue(panel.text() != "planted", panel.toString())
    assertTrue("no lens server here" in panel?.error.orEmpty(), panel?.error)
  }

  @Test
  fun aUsersLensSaysWhenTheServerCouldNotEnterItsSandbox() {
    macOnly(NEEDS_LENS_SERVER)
    lens(lenses.resolve("panel"), LensSlot.RIGHT, "mine")
    // A process already in a sandbox may not enter another.
    val inASandbox = listOf("/usr/bin/sandbox-exec", "-p", "(version 1)(allow default)")
    val runtime = runtime(LensSlot.RIGHT, servers { TestLensServers.process(inASandbox).also(started::add) }).apply { start() }
    val panel = runtime.awaitPanel { it?.error != null }
    assertNull(panel?.tree)
    assertTrue("could not enter its sandbox" in panel?.error.orEmpty(), panel?.error)
    assertEquals(1, started.size)
  }

  @Test
  fun withoutAServerAUsersLensSaysWhy() {
    lens(lenses.resolve("panel"), LensSlot.RIGHT, "mine")
    val runtime = runtime(LensSlot.RIGHT, servers { throw IOException("no lens server here") }).apply { start() }
    val panel = runtime.awaitPanel { it?.error != null }
    assertTrue("no lens server here" in panel?.error.orEmpty(), panel?.error)
  }
}
