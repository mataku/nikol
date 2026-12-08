package io.github.mataku.nikol.app.docshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.application
import io.github.mataku.nikol.app.AppWindow
import io.github.mataku.nikol.app.AppWindowHost
import io.github.mataku.nikol.app.DEFAULT_WINDOW_SIZE
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.lens.runtime.LensLog
import io.github.mataku.nikol.app.lens.AppLenses
import io.github.mataku.nikol.app.lens.LensFolders
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.terminal.GridSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.system.exitProcess

private const val LENS_WAIT_MILLIS = 20_000L
private const val SETTLE_MILLIS = 1_500L
private const val DONE_WAIT_MILLIS = 120_000L
private const val DONE_POLL_MILLIS = 100L
private const val SYSTEM_PATH = "/usr/bin:/bin:/usr/sbin:/sbin"

// Wider than a new window by enough that the popup in the middle of the lenses picture clears the side panel; every picture takes it, so that the README shows their text at one size.
val DOC_SHOTS_WINDOW_SIZE = DpSize(DEFAULT_WINDOW_SIZE.width + 60.dp, DEFAULT_WINDOW_SIZE.height)

/** What the fake `docker` prints for `docker ps`, so that the containers lens shows the same list on every machine, Docker or not. */
private val CONTAINERS = listOf(
  """{"ID":"a1","Names":"shop-web-1","Image":"node:22","State":"running","Status":"Up 2 hours","Ports":"0.0.0.0:3000->3000/tcp","Labels":"com.docker.compose.project=shop"}""",
  """{"ID":"a2","Names":"shop-api-1","Image":"shop-api:dev","State":"running","Status":"Up 2 hours","Ports":"0.0.0.0:8080->8080/tcp","Labels":"com.docker.compose.project=shop"}""",
  """{"ID":"a3","Names":"shop-db-1","Image":"postgres:17","State":"running","Status":"Up 2 hours (healthy)","Ports":"0.0.0.0:5432->5432/tcp","Labels":"com.docker.compose.project=shop"}""",
  """{"ID":"a4","Names":"shop-worker-1","Image":"shop-api:dev","State":"exited","Status":"Exited (0) 40 minutes ago","Ports":"","Labels":"com.docker.compose.project=shop"}""",
  """{"ID":"b1","Names":"blog-app-1","Image":"ruby:3.4","State":"exited","Status":"Exited (0) 3 days ago","Ports":"","Labels":"com.docker.compose.project=blog"}""",
  """{"ID":"c1","Names":"mailpit","Image":"axllent/mailpit","State":"running","Status":"Up 5 hours","Ports":"0.0.0.0:8025->8025/tcp","Labels":""}""",
  """{"ID":"c2","Names":"redis","Image":"redis:7","State":"running","Status":"Up 5 hours","Ports":"6379/tcp","Labels":""}""",
)

/**
 * Opens one scene of [SCENES] in a real window for `scripts/doc-shots.sh` to capture, then waits for the file it is given before it quits.
 * It reads nothing of the user's: no settings, no saved workspaces, no lenses but the examples, and no shell, not even the login shell lenses take their PATH from; the lenses' home is an empty folder.
 */
fun main(args: Array<String>) {
  val name = args.getOrNull(0)
  val scene = SCENES[name]?.invoke()
  if (scene == null || args.size != 2) {
    System.err.println("usage: DocShots <${SCENES.keys.joinToString("|")}> <file that ends the scene>")
    exitProcess(2)
  }
  val done = Path(args[1])
  val work = Files.createTempDirectory("nikol-doc-shots")
  Runtime.getRuntime().addShutdownHook(Thread { work.toFile().deleteRecursively() })
  val home = work.resolve("home").createDirectories().toRealPath()
  val bin = fakeDocker(work)
  val folders = LensFolders(exampleLenses(work.resolve("lenses"), scene.lenses - FOOTER), work.resolve("bundled-lenses"), work.resolve("lens-data"))
  if (MARKDOWN in scene.lenses) openedMarkdown(home, folders.data)
  val state = MutableStateFlow(scene.state)
  val sessions = scene.screens.mapValues { (_, screen) ->
    TerminalSession(ScriptedProcess(screen.program, screen.directory, screen.draw), GridSize.DEFAULT, scene.state.theme) {}.also { it.start() }
  }
  application {
    LaunchedEffect(Unit) {
      waitForDone(done)
      exitApplication()
    }
    val lenses = remember { AppLenses(state, { null }, AgentSessions.NONE, home, LensLog(work.resolve("lenses.log")), {}, folders, execPath = { "$bin:$SYSTEM_PATH" }) }
    val popupLenses by lenses.popups.popupLenses.collectAsState()
    val keys = remember(popupLenses) { keyMap(Settings().keys, popupLenses.map { PopupLens(it.id, it.name) }) }
    val host = remember { AppWindowHost(terminals = sessions::get, agentIconFiles = { emptyMap() }, onFirstSize = {}, windowSize = DOC_SHOTS_WINDOW_SIZE) }
    AppWindow(scene.state, keys, popupLenses, lenses, host) {}
    LaunchedEffect(Unit) { announceReady(lenses, scene) }
  }
}

/** A folder with a `docker` that prints [CONTAINERS] for `docker ps` and does nothing else, to put first on the lenses' PATH. */
fun fakeDocker(work: Path): Path {
  val bin = work.resolve("bin").createDirectories()
  val docker = bin.resolve("docker")
  docker.writeText("#!/bin/sh\nif [ \"$1\" = ps ]; then cat <<'EOF'\n${CONTAINERS.joinToString("\n")}\nEOF\nfi\n")
  docker.toFile().setExecutable(true, true)
  return bin
}

/** The find bar's notes in the fake home, as the file the Markdown lens opened last, so that its panel shows them from the start. */
fun openedMarkdown(home: Path, lensData: Path): Path {
  val notes = home.resolve("src/nikol/docs/find-bar.md")
  notes.parent.createDirectories()
  notes.writeText(FIND_BAR_NOTES)
  lensData.resolve(MARKDOWN).createDirectories().resolve("last.txt").writeText(notes.toString())
  return notes
}

private val FIND_BAR_NOTES = """
  # Find bar

  Searches the scrollback of the tab on screen.

  ## Keys

  - **⌘F** opens the bar, or selects its text when it is open
  - **Enter** and **⇧Enter** go to the next and the previous match
  - **Escape** closes the bar and leaves the selection

  ## An empty query

  The review found that an empty query selected the whole scrollback. It now matches nothing:

  ```kotlin
  if (query.isEmpty()) return null
  ```
""".trimIndent() + "\n"

/** Copies the example lenses named in [ids] into [target] and turns them on, since every example ships turned off. */
@OptIn(ExperimentalPathApi::class)
private fun exampleLenses(target: Path, ids: Set<String>): Path {
  target.createDirectories()
  for (id in ids) {
    val copy = target.resolve(id)
    Path("examples/lenses", id).copyToRecursively(copy, followLinks = false, overwrite = true)
    val manifest = copy.resolve("manifest.json")
    manifest.writeText(manifest.readText().replace("\"enabled\": false", "\"enabled\": true"))
  }
  return target
}

private suspend fun announceReady(lenses: AppLenses, scene: Scene) {
  val waits = buildList<Flow<Any?>> {
    add(lenses.footer.panel)
    add(lenses.sidebar.panel)
    add(lenses.header.panel)
    if ("agents" in scene.lenses) add(lenses.right.panel)
    if (scene.state.overlays.popupLens != null) add(lenses.popups.panel)
    scene.state.sideLens?.let { id -> add(lenses.sides.views.map { views -> views.firstOrNull { it.id == id }?.panel }) }
  }
  val loaded = withTimeoutOrNull(LENS_WAIT_MILLIS) { waits.forEach { flow -> flow.first { it != null } } }
  if (loaded == null) System.err.println("doc-shots: a lens did not draw within ${LENS_WAIT_MILLIS / 1000} s; the picture may lack it")
  delay(SETTLE_MILLIS)
  println("nikol-doc-shots ready ${ProcessHandle.current().pid()}")
  System.out.flush()
}

private suspend fun waitForDone(done: Path) = withContext(Dispatchers.IO) {
  withTimeoutOrNull(DONE_WAIT_MILLIS) {
    while (!done.exists()) delay(DONE_POLL_MILLIS)
  }
}
