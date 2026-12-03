package io.github.mataku.nikol.docshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import io.github.mataku.nikol.AppWindow
import io.github.mataku.nikol.AppWindowHost
import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.mod.ModLog
import io.github.mataku.nikol.mod.app.AppMods
import io.github.mataku.nikol.mod.app.ModFolders
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.session.TerminalSession
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.terminal.GridSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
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

private const val MOD_WAIT_MILLIS = 20_000L
private const val SETTLE_MILLIS = 1_500L
private const val DONE_WAIT_MILLIS = 120_000L
private const val DONE_POLL_MILLIS = 100L
private const val SYSTEM_PATH = "/usr/bin:/bin:/usr/sbin:/sbin"

/** What the fake `docker` prints for `docker ps`, so that the containers mod shows the same list on every machine, Docker or not. */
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
 * It reads nothing of the user's: no settings, no saved workspaces, no mods but the examples, and no shell, not even the login shell mods take their PATH from; the mods' home is an empty folder.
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
  val home = work.resolve("home").createDirectories()
  val bin = fakeDocker(work)
  val folders = ModFolders(exampleMods(work.resolve("mods"), scene.mods - FOOTER), work.resolve("bundled-mods"), work.resolve("mod-data"))
  val state = MutableStateFlow(scene.state)
  val sessions = scene.screens.mapValues { (_, screen) ->
    TerminalSession(ScriptedProcess(screen.program, screen.directory, screen.draw), GridSize.DEFAULT, scene.state.theme) {}.also { it.start() }
  }
  application {
    LaunchedEffect(Unit) {
      waitForDone(done)
      exitApplication()
    }
    val mods = remember { AppMods(state, { null }, AgentSessions.NONE, home, ModLog(work.resolve("mods.log")), {}, folders, execPath = { "$bin:$SYSTEM_PATH" }) }
    val popupMods by mods.popups.popupMods.collectAsState()
    val keys = remember(popupMods) { keyMap(Settings().keys, popupMods.map { PopupMod(it.id, it.name) }) }
    val host = remember { AppWindowHost(terminals = sessions::get, agentIconFiles = { emptyMap() }, onFirstSize = {}) }
    AppWindow(scene.state, keys, popupMods, mods, host) {}
    LaunchedEffect(Unit) { announceReady(mods, scene) }
  }
}

/** A folder with a `docker` that prints [CONTAINERS] for `docker ps` and does nothing else, to put first on the mods' PATH. */
fun fakeDocker(work: Path): Path {
  val bin = work.resolve("bin").createDirectories()
  val docker = bin.resolve("docker")
  docker.writeText("#!/bin/sh\nif [ \"$1\" = ps ]; then cat <<'EOF'\n${CONTAINERS.joinToString("\n")}\nEOF\nfi\n")
  docker.toFile().setExecutable(true, true)
  return bin
}

/** Copies the example mods named in [ids] into [target] and turns them on, since every example ships turned off. */
@OptIn(ExperimentalPathApi::class)
private fun exampleMods(target: Path, ids: Set<String>): Path {
  target.createDirectories()
  for (id in ids) {
    val copy = target.resolve(id)
    Path("examples/mods", id).copyToRecursively(copy, followLinks = false, overwrite = true)
    val manifest = copy.resolve("manifest.json")
    manifest.writeText(manifest.readText().replace("\"enabled\": false", "\"enabled\": true"))
  }
  return target
}

private suspend fun announceReady(mods: AppMods, scene: Scene) {
  val waits = buildList<StateFlow<Any?>> {
    add(mods.footer.panel)
    if ("agents" in scene.mods) add(mods.right.panel)
    if (scene.state.overlays.popupMod != null) add(mods.popups.panel)
  }
  val loaded = withTimeoutOrNull(MOD_WAIT_MILLIS) { waits.forEach { flow -> flow.first { it != null } } }
  if (loaded == null) System.err.println("doc-shots: a mod did not draw within ${MOD_WAIT_MILLIS / 1000} s; the picture may lack it")
  delay(SETTLE_MILLIS)
  println("nikol-doc-shots ready ${ProcessHandle.current().pid()}")
  System.out.flush()
}

private suspend fun waitForDone(done: Path) = withContext(Dispatchers.IO) {
  withTimeoutOrNull(DONE_WAIT_MILLIS) {
    while (!done.exists()) delay(DONE_POLL_MILLIS)
  }
}
