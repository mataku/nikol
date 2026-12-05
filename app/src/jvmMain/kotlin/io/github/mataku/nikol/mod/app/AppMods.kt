package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.mod.ModData
import io.github.mataku.nikol.mod.ModFiles
import io.github.mataku.nikol.mod.ModLog
import io.github.mataku.nikol.mod.ModRuntime
import io.github.mataku.nikol.mod.ModSlot
import io.github.mataku.nikol.mod.dockBadgeCounts
import io.github.mataku.nikol.mod.SideMods
import io.github.mataku.nikol.mod.defaultBundledModsPath
import io.github.mataku.nikol.mod.defaultModDataPath
import io.github.mataku.nikol.mod.installBundledMods
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.process.loginPath
import io.github.mataku.nikol.process.loginShell
import io.github.mataku.nikol.settings.defaultConfigDirectory
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.waitingDockCount
import io.github.mataku.nikol.terminal.Foreground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Path
import java.util.concurrent.Executors
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/** Where the app's mods come from and keep their data. */
data class ModFolders(val mods: Path, val bundled: Path, val data: Path) {
  companion object {
    fun default() = ModFolders(defaultConfigDirectory().resolve("mods"), defaultBundledModsPath(), defaultModDataPath())
  }
}

/** The app's mods: the right panel, popups, the footer, the sidebar and side mods, the terminals they open and their dock badges, started together and closed together. */
class AppMods(
  state: StateFlow<AppState>,
  foregroundOf: (TerminalId) -> Foreground?,
  agentSessions: AgentSessions,
  private val home: Path,
  private val log: ModLog,
  private val run: (Command) -> Unit,
  private val folders: ModFolders = ModFolders.default(),
  private val execPath: (onFallback: (String) -> Unit) -> String = { onFallback -> loginPath(loginShell(), System.getenv("PATH").orEmpty(), onFallback = onFallback) },
) : AutoCloseable {
  // One copy of the state for every mod, since finding agents' sessions keeps a cache that is not shared across threads.
  private val stateThread = Executors.newSingleThreadExecutor { Thread(it, "nikol-mod-state").apply { isDaemon = true } }
  private val stateScope = CoroutineScope(stateThread.asCoroutineDispatcher())

  // Filled once the popup runtime exists, which itself reads these states.
  private val popupList = MutableStateFlow<List<PopupMod>>(emptyList())

  // Filled from the sidebar runtime, which itself reads these states, so that every mod sees the layout the sidebar shows.
  private val sidebarLayout = MutableStateFlow<String?>(null)

  // Built apart from the state, which changes with every turn of a title spinner while the keys rarely do.
  private val modKeys = combine(state.map { it.settings.keys }.distinctUntilChanged(), popupList) { keys, popupMods -> keyMap(keys, popupMods) }
  private val modStates = ModSessions(foregroundOf, agentSessions).let { sessions ->
    combine(state, modKeys, sidebarLayout) { state, keys, layout ->
      sessions.retain(state.terminals.keys)
      modState(state, keys, layout, sessions::sessionOf)
    }
  }.shareIn(stateScope, SharingStarted.Eagerly, replay = 1)
  private val execEnvironment by lazy {
    System.getenv() + ("PATH" to execPath { log.write("exec: $it") })
  }

  init {
    // Read ahead of the first popup, whose first program would otherwise wait on the login shell.
    thread(name = "nikol-login-path", isDaemon = true) { execEnvironment }
  }

  private val bundledMods = folders.bundled.also { installBundledMods(it, log::write) }
  private val data = ModData(folders.data)
  val terminals = ModTerminals { state.value.theme }

  private fun runtime(slot: ModSlot, selected: Flow<String?>? = null, only: String? = null, shown: Flow<Boolean>? = null): ModRuntime = ModRuntime(
    modsDir = folders.mods,
    files = ModFiles(home),
    states = modStates,
    runCommand = { name, args -> modCommand(name, args)?.let { command -> SwingUtilities.invokeLater { run(command) } } },
    runUserCommand = { name, args, mod ->
      modCommand(name, args, byUser = true, mod = mod)?.let { command ->
        // Checked here, on the mod's thread, rather than in the store: a folder under a network mount that stopped answering would hold the window until the mount timed out.
        val refusal = (command as? Command.ResumeAgent)?.let { resume -> resumeRefusal(resume, modStates.replayCache.lastOrNull()) { File(it).isDirectory } }
        SwingUtilities.invokeLater { run(if (refusal == null) command else Command.ShowModNotice(mod, refusal)) }
      }
    },
    log = log::write,
    slot = slot,
    selected = selected,
    execEnvironment = { execEnvironment },
    bundledDir = bundledMods,
    only = only,
    data = data,
    shown = shown,
    terminals = terminals,
    showSide = { id, props ->
      sides.open(id, props)
      SwingUtilities.invokeLater { run(Command.ShowSide(id)) }
    },
    showNotice = { name, text -> SwingUtilities.invokeLater { run(Command.ShowModNotice(name, text)) } },
  )

  val right = runtime(ModSlot.RIGHT).apply { start() }
  val popups = runtime(ModSlot.POPUP, state.map { it.overlays.popupMod }).apply { start() }
  val footer = runtime(ModSlot.FOOTER).apply { start() }
  val sidebar = runtime(ModSlot.SIDEBAR).apply { start() }
  val sides: SideMods = SideMods(right.sideMods) { id -> runtime(ModSlot.SIDE, only = id, shown = state.map { it.sideMod == id }) }
  private val dockBadges = DockBadges(
    combine(right.dockBadge, popups.dockBadge, combine(footer.dockBadge, sidebar.dockBadge) { foot, bar -> foot + bar }, sides.dockBadges, state.map { it.waitingDockCount to it.settings.dockBadge.mods }.distinctUntilChanged()) { right, popup, foot, side, (waiting, showMods) ->
      dockBadgeCounts(listOf(right, popup, foot) + side, waiting, showMods)
    },
    taskbarDockBadge(),
  )

  init {
    stateScope.launch { popups.popupMods.collect { listed -> popupList.value = listed.map { PopupMod(it.id, it.name) } } }
    stateScope.launch { sidebar.layout.collect { sidebarLayout.value = it?.layout } }
  }

  override fun close() {
    right.close()
    popups.close()
    footer.close()
    sidebar.close()
    sides.close()
    dockBadges.close()
    terminals.close()
  }
}
