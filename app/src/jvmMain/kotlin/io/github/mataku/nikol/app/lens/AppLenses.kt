package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.lens.runtime.LensActions
import io.github.mataku.nikol.lens.runtime.LensData
import io.github.mataku.nikol.lens.runtime.LensFiles
import io.github.mataku.nikol.lens.runtime.LensHeader
import io.github.mataku.nikol.lens.runtime.ListedLens
import io.github.mataku.nikol.lens.runtime.LensLog
import io.github.mataku.nikol.lens.runtime.LensRuntime
import io.github.mataku.nikol.lens.runtime.LensServers
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.runtime.dockBadgeCounts
import io.github.mataku.nikol.lens.runtime.SharedLensState
import io.github.mataku.nikol.lens.runtime.SideLenses
import io.github.mataku.nikol.lens.runtime.defaultBundledLensesPath
import io.github.mataku.nikol.lens.runtime.defaultLensDataPath
import io.github.mataku.nikol.app.process.LensServerProcess
import io.github.mataku.nikol.lens.runtime.installBundledLenses
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.process.loginPath
import io.github.mataku.nikol.platform.process.loginShell
import io.github.mataku.nikol.app.settings.defaultConfigDirectory
import io.github.mataku.nikol.app.state.ACTION_LABEL
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.waitingDockCount
import io.github.mataku.nikol.app.terminal.Foreground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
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

/** Where the app's lenses and the user's actions come from, and where lenses keep their data. */
data class LensFolders(val lenses: Path, val bundled: Path, val data: Path, val actions: Path = lenses.resolveSibling("actions")) {
  companion object {
    fun default() = LensFolders(defaultConfigDirectory().resolve("lenses"), defaultBundledLensesPath(), defaultLensDataPath())
  }
}

/** The app's lenses: the right panel, popups, the footer, the sidebar and side lenses, the terminals they open and their dock badges, started together and closed together. */
class AppLenses(
  state: StateFlow<AppState>,
  foregroundOf: (TerminalId) -> Foreground?,
  agentSessions: AgentSessions,
  private val home: Path,
  private val log: LensLog,
  private val run: (Command) -> Unit,
  private val folders: LensFolders = LensFolders.default(),
  private val execPath: (onFallback: (String) -> Unit) -> String = { onFallback -> loginPath(loginShell(), System.getenv("PATH").orEmpty(), onFallback = onFallback) },
  /** The folder of `nikol agent`'s runs, where workers write: a lens reads no file through a link in it. */
  private val runs: Path? = null,
) : AutoCloseable {
  // One copy of the state for every lens, since finding agents' sessions keeps a cache that is not shared across threads.
  private val stateThread = Executors.newSingleThreadExecutor { Thread(it, "nikol-lens-state").apply { isDaemon = true } }
  private val stateScope = CoroutineScope(stateThread.asCoroutineDispatcher())

  // Filled once the popup runtime exists, which itself reads these states.
  private val popupList = MutableStateFlow<List<PopupLens>>(emptyList())

  // Filled from the sidebar runtime, which itself reads these states, so that every lens sees the layout the sidebar shows.
  private val sidebarLayout = MutableStateFlow<String?>(null)

  // Filled from the lenses' listing, which the runtimes make, so that the header lens learns what its buttons may open.
  private val headerItems = MutableStateFlow(LensHeader())

  // Built apart from the state, which changes with every turn of a title spinner while the keys rarely do.
  private val lensKeys = combine(state.map { it.settings.keys }.distinctUntilChanged(), popupList) { keys, popupLenses -> keyMap(keys, popupLenses) }
  private val lensStates = LensSessions(foregroundOf, agentSessions).let { sessions ->
    combine(state, lensKeys, sidebarLayout, headerItems) { state, keys, layout, header ->
      sessions.retain(state.terminals.keys)
      lensState(state, keys, layout, header, sessions::sessionOf)
    }
      // Compared and wrapped once here, so that every runtime shares one copy and one JSON of each state that changed, rather than comparing and encoding it again.
      .distinctUntilChanged()
      .map(::SharedLensState)
  }.shareIn(stateScope, SharingStarted.Eagerly, replay = 1)
  private val execEnvironment by lazy {
    System.getenv() + ("PATH" to execPath { log.write("exec: $it") })
  }

  init {
    // Read ahead of the first popup, whose first program would otherwise wait on the login shell.
    thread(name = "nikol-login-path", isDaemon = true) { execEnvironment }
  }

  private val bundledLenses = folders.bundled.also { installBundledLenses(it, log::write) }
  private val data = LensData(folders.data)
  val terminals = LensTerminals { state.value.theme }

  // Started at once rather than with the first lens, so that the sidebar, the footer and the header's lenses do not wait for it to start.
  private val lensServers = LensServers(start = { LensServerProcess.start(log::write) }, log = log::write).also { it.startEarly() }

  private fun runtime(slot: LensSlot, selected: Flow<String?>? = null, only: String? = null, shown: Flow<Boolean>? = null): LensRuntime = LensRuntime(
    lensesDir = folders.lenses,
    files = LensFiles(home, unlinked = runs),
    states = lensStates,
    runCommand = { name, args -> lensCommand(name, args)?.let { command -> SwingUtilities.invokeLater { run(command) } } },
    runUserCommand = { name, args, lens ->
      lensCommand(name, args, byUser = true, lens = lens)?.let { command ->
        // Checked here, on the lens's thread, rather than in the store: a folder under a network mount that stopped answering would hold the window until the mount timed out.
        afterFolderLook(command, lens, lensStates.replayCache.lastOrNull()?.state, { File(it).isDirectory }, System::nanoTime)?.let { checked -> SwingUtilities.invokeLater { run(checked) } }
      }
    },
    log = log::write,
    slot = slot,
    selected = selected,
    execEnvironment = { execEnvironment },
    bundledDir = bundledLenses,
    only = only,
    data = data,
    shown = shown,
    terminals = terminals,
    showSide = { id, props ->
      sides.open(id, props)
      SwingUtilities.invokeLater { run(Command.ShowSide(id)) }
    },
    hideSide = { id -> SwingUtilities.invokeLater { run(Command.HideSide(id)) } },
    showNotice = { name, text -> SwingUtilities.invokeLater { run(Command.ShowLensNotice(name, text)) } },
    engines = lensServers,
  )

  // Every command of an action counts as the user's: only a key or the shortcut list starts one, and it ends within its time limit.
  val actions = LensActions(
    actionsDir = folders.actions,
    home = home,
    state = { lensStates.replayCache.lastOrNull() },
    runCommand = { name, args, action ->
      lensCommand(name, args, byUser = true, lens = action)?.let { command ->
        afterFolderLook(command, action, lensStates.replayCache.lastOrNull()?.state, { File(it).isDirectory }, System::nanoTime)?.let { checked -> SwingUtilities.invokeLater { run(checked) } }
      }
    },
    showNotice = { name, text -> SwingUtilities.invokeLater { run(Command.ShowLensNotice(name, text, ACTION_LABEL)) } },
    log = log::write,
    execEnvironment = { execEnvironment },
    engines = lensServers,
  ).apply { start() }

  val right = runtime(LensSlot.RIGHT).apply { start() }
  val popups = runtime(LensSlot.POPUP, state.map { it.overlays.popupLens }).apply { start() }
  val footer = runtime(LensSlot.FOOTER).apply { start() }
  val sidebar = runtime(LensSlot.SIDEBAR).apply { start() }
  val header = runtime(LensSlot.HEADER).apply { start() }
  val sides: SideLenses = SideLenses(right.sideLenses) { id -> runtime(LensSlot.SIDE, only = id, shown = state.map { it.sideLens == id }) }
  private val dockBadges = DockBadges(
    combine(right.dockBadge, popups.dockBadge, combine(footer.dockBadge, sidebar.dockBadge, header.dockBadge) { foot, bar, head -> foot + bar + head }, sides.dockBadges, state.map { it.waitingDockCount to it.settings.dockBadge.lenses }.distinctUntilChanged()) { right, popup, foot, side, (waiting, showLenses) ->
      dockBadgeCounts(listOf(right, popup, foot) + side, waiting, showLenses)
    },
    taskbarDockBadge(),
  )

  init {
    stateScope.launch { popups.popupLenses.collect { listed -> popupList.value = listed.map { PopupLens(it.id, it.name) } } }
    stateScope.launch { sidebar.layout.collect { sidebarLayout.value = it?.layout } }
    // The number of the question last put on screen, set once the store has taken it, so that the look below never runs ahead of the showing.
    val presented = MutableStateFlow<Int?>(null)
    stateScope.launch {
      var shown: Int? = null
      actions.question.map { it?.number }.distinctUntilChanged().collect { asked ->
        val before = shown
        shown = asked
        SwingUtilities.invokeLater {
          if (asked != null) {
            run(Command.ShowActionQuestion(asked))
            presented.value = asked
          } else if (before != null) {
            run(Command.HideActionQuestion(before))
          }
        }
      }
    }
    stateScope.launch {
      // The panel's tree changes on every render of its lens, while what the header needs of it, its folder, name and button, rarely does.
      val panel = right.panel.map { panel -> panel?.takeIf { it.id.isNotEmpty() }?.let { ListedLens(it.id, it.name, it.button) } }.distinctUntilChanged()
      combine(popups.popupLenses, panel, right.sideLenses) { popupLenses, panelLens, sideLenses -> headerTargets(popupLenses, panelLens, sideLenses).map(::lensHeaderItem) }
        .distinctUntilChanged()
        .collect { headerItems.value = LensHeader(it) }
    }
    stateScope.launch {
      // Whatever took the question off the screen, Esc, a click outside, another tab or a popup, answers it with nothing; one already answered is not asked any more, and this does nothing.
      // Compared with what is on screen now rather than followed change by change: a question shown and closed between two looks would otherwise never be answered, and its action would wait for good.
      combine(state.map { it.overlays.actionQuestion }.distinctUntilChanged(), presented) { onScreen, put -> put?.takeIf { it != onScreen } }.collect { gone -> gone?.let(actions::cancel) }
    }
  }

  override fun close() {
    actions.close()
    right.close()
    popups.close()
    footer.close()
    sidebar.close()
    header.close()
    sides.close()
    dockBadges.close()
    terminals.close()
    lensServers.close()
    stateScope.cancel()
    stateThread.shutdown()
  }
}
