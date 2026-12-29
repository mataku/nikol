package io.github.mataku.nikol.app

import io.github.mataku.nikol.app.scheduler.SchedulerClock
import io.github.mataku.nikol.app.scheduler.SchedulerFolder
import io.github.mataku.nikol.app.scheduler.TASK_FILE_NAME
import io.github.mataku.nikol.app.ui.mac.onSystemWake
import io.github.mataku.nikol.ui.core.mac.MenuBarContent
import io.github.mataku.nikol.ui.core.mac.LocalMenuBar
import io.github.mataku.nikol.app.state.namedWorkspaces
import io.github.mataku.nikol.app.chrome.appMenuBar
import io.github.mataku.nikol.app.chrome.chosenInAnotherWindow
import io.github.mataku.nikol.app.ui.keyShortcutOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import io.github.mataku.nikol.app.git.PanePlaceWatch
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.input.UserAction
import io.github.mataku.nikol.app.input.ActionPresses
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.lens.runtime.LensLog
import io.github.mataku.nikol.app.lens.AppLenses
import io.github.mataku.nikol.app.lens.LensFolders
import io.github.mataku.nikol.lens.runtime.defaultLensLogPath
import io.github.mataku.nikol.app.webview.WebViewOverlay
import io.github.mataku.nikol.app.persist.LayoutFile
import io.github.mataku.nikol.app.persist.LayoutLoad
import io.github.mataku.nikol.app.persist.defaultLayoutPath
import io.github.mataku.nikol.app.persist.loadLayout
import io.github.mataku.nikol.app.persist.WindowFile
import io.github.mataku.nikol.app.persist.defaultWindowPath
import io.github.mataku.nikol.app.persist.loadWindow
import io.github.mataku.nikol.terminal.runtime.process.DeferredProcess
import io.github.mataku.nikol.terminal.runtime.process.PtyProcess
import io.github.mataku.nikol.terminal.runtime.server.RemoteProcess
import io.github.mataku.nikol.app.session.TerminalServers
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.platform.process.localHostName
import io.github.mataku.nikol.app.session.FileAgentSessions
import io.github.mataku.nikol.app.session.ForegroundWatch
import io.github.mataku.nikol.platform.process.loginShell
import io.github.mataku.nikol.app.session.SessionHost
import io.github.mataku.nikol.app.ui.mac.AppMenuHandlers
import io.github.mataku.nikol.app.ui.mac.QuitMenu
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsCodec
import io.github.mataku.nikol.app.settings.SettingsFile
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.settings.SettingsSaver
import io.github.mataku.nikol.app.settings.AgentIconFolder
import io.github.mataku.nikol.app.settings.ThemeFolder
import io.github.mataku.nikol.app.settings.defaultConfigDirectory
import io.github.mataku.nikol.app.settings.defaultSettingsPath
import io.github.mataku.nikol.app.chrome.quitTheOtherWayLabel
import io.github.mataku.nikol.app.state.AppStore
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.LayoutSaver
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import io.github.mataku.nikol.app.state.projectFormStart
import io.github.mataku.nikol.app.ui.AboutWindow
import io.github.mataku.nikol.app.ui.ProjectFormWindow
import io.github.mataku.nikol.app.ui.TaskFormWindow
import io.github.mataku.nikol.app.scheduler.scheduledLine
import io.github.mataku.nikol.app.scheduler.taskFormProblem
import io.github.mataku.nikol.app.scheduler.taskFormStart
import io.github.mataku.nikol.app.sound.platformSounds
import io.github.mataku.nikol.app.ui.AwtClipboard
import io.github.mataku.nikol.app.ui.LatencyProbe
import io.github.mataku.nikol.app.ui.AgentFolders
import io.github.mataku.nikol.app.ui.SettingsWindow
import io.github.mataku.nikol.app.ui.SidebarOverride
import io.github.mataku.nikol.lens.runtime.LensLayout
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.app.control.AgentRunService
import io.github.mataku.nikol.app.chrome.ProjectMenu
import io.github.mataku.nikol.app.control.OrchestratorFolder
import io.github.mataku.nikol.app.control.ProjectFolder
import io.github.mataku.nikol.app.control.defaultProjectsFolder
import io.github.mataku.nikol.app.control.defaultResumeScriptFolder
import io.github.mataku.nikol.app.control.defaultStartScriptFolder
import io.github.mataku.nikol.app.control.RoleFiles
import io.github.mataku.nikol.app.control.RunFolders
import io.github.mataku.nikol.app.control.CliLink
import io.github.mataku.nikol.app.control.defaultRunsFolder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import io.github.mataku.nikol.platform.control.SocketPlatform
import io.github.mataku.nikol.app.control.UnixSocketServer
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.app.delegation.MonotonicClock
import java.io.IOException
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import javax.swing.SwingUtilities
import androidx.compose.runtime.getValue


/**
 * What sets a launch apart from the user's own: how a tab's program starts, and whether the window is [throwaway],
 * one for a benchmark or a test command that must neither open the saved workspaces nor replace them, nor answer `nikol agent`.
 * [onStarted] gets the store before the window opens. Without [exitProcessOnExit], [launchApp] returns once the app has quit.
 */
class AppLaunch(
  val newProcess: (directory: String?) -> TerminalProcess,
  val throwaway: Boolean,
  val probe: LatencyProbe? = null,
  val onStarted: (AppStore) -> Unit = {},
  val exitProcessOnExit: Boolean = true,
)

fun main() {
  val command = System.getenv("NIKOL_COMMAND")
  val probe = LatencyProbe.fromEnvironment()
  launchApp(AppLaunch({ directory -> newShell(command, directory) }, throwaway = command != null || probe != null, probe))
}

fun launchApp(launch: AppLaunch) {
  val webViewOverlay = WebViewOverlay.of(System.getenv("NIKOL_WEBVIEW_OVERLAY"))
  // Set before the first window: Compose reads it once, when it makes its first popup layer.
  if (webViewOverlay == WebViewOverlay.WINDOW) System.setProperty("compose.layers.type", "WINDOW")
  val host = SessionHost(Theme.DEFAULT, TerminalServers, ForegroundWatch(ProcessPlatform.current.processEvents()), launch.newProcess)
  // Looked for off the UI thread before the first tab: restoring asks the server which programs it kept, and a server busy after a quit that kept them is waited for.
  val serverLooked = CompletableFuture.runAsync({ TerminalServers.current() }, { thread(name = "terminal-server-look", isDaemon = true) { it.run() } })
  val settingsFile = SettingsFile(defaultSettingsPath())
  val settings = loadSettings(settingsFile)
  val saver = SettingsSaver(settingsFile, settings.load)
  val probe = launch.probe
  val layoutFile = if (!launch.throwaway) defaultLayoutPath().let { LayoutFile(it, loadLayout(it)) } else null
  val windowPath = if (!launch.throwaway) defaultWindowPath() else null
  val savedWindow = windowPath?.let(::loadWindow)
  val windowFile = windowPath?.let(::WindowFile)
  val savedLayout = layoutFile?.let { (it.load as? LayoutLoad.Loaded)?.layout }?.takeIf { settings.settings.restoreWorkspaces }
  // Without a layout to restore no tab comes back to kept programs, which would otherwise run unseen until the next quit.
  if (layoutFile != null && savedLayout == null) thread(name = "nikol-discard-kept", isDaemon = true) { host.discard(host.kept().running) }
  val agentSessions = FileAgentSessions()
  val soundFolder = defaultConfigDirectory().resolve("sounds")
  val sounds = platformSounds(soundFolder)
  val themeFolder = ThemeFolder(defaultConfigDirectory().resolve("themes"))
  val agentIconFolder = AgentIconFolder(defaultConfigDirectory().resolve("icons"))
  val lensFolders = LensFolders.default()
  val roleFiles = RoleFiles(defaultConfigDirectory().resolve("roles"))
  val orchestratorFolder = defaultLayoutPath().parent.resolve("orchestrator")
  val projectFolder = ProjectFolder(roleFiles, defaultProjectsFolder())
  val hostName = localHostName()
  // Posts only after start(), below, by which time the store exists.
  lateinit var schedulerStore: AppStore
  val schedulerFolder = SchedulerFolder(defaultConfigDirectory().resolve(TASK_FILE_NAME)) { command -> SwingUtilities.invokeLater { schedulerStore.run(command) } }
  val store = AppStore(
    host,
    AwtClipboard(),
    settings,
    saver::save,
    layoutFile ?: LayoutSaver.NONE,
    agentSessions,
    hostName,
    sounds,
    themeFolder,
    orchestratorFiles = OrchestratorFolder(roleFiles, orchestratorFolder),
    resumeScripts = defaultResumeScriptFolder(),
    schedulerFiles = schedulerFolder,
    projectFiles = projectFolder,
  ) {
    SwingUtilities.invokeLater(it)
  }
  schedulerStore = store
  schedulerFolder.start()
  val schedulerClock = SchedulerClock(store.state, { names -> SwingUtilities.invokeLater { store.run(Command.SchedulerFire(names)) } })
  onSystemWake(schedulerClock::rearm)
  layoutFile?.source = store::snapshot
  val answersAgents = AtomicBoolean(false)
  val agentFolders = AgentFolders(roleFiles.folder, orchestratorFolder, RunFolders(defaultRunsFolder(), { store.state.value }, answersAgents::get), CliLink.current.command(), projectFolder.path)
  val settingsFrontRequests = mutableIntStateOf(0)
  val aboutFrontRequests = mutableIntStateOf(0)
  val projectFrontRequests = mutableIntStateOf(0)
  val taskFrontRequests = mutableIntStateOf(0)
  val mainFrontRequests = mutableIntStateOf(0)
  // Set once the lenses exist, which themselves take this function.
  var runAction: (String) -> Unit = {}
  val actionPresses = ActionPresses(MonotonicClock::millis)
  val run: (Command) -> Unit = { command ->
    if (command is Command.RunAction && actionPresses.isPress(command.id)) runAction(command.id)
    if (command is Command.OpenSettings && store.state.value.overlays.showingSettings) settingsFrontRequests.intValue++
    if (command == Command.OpenAbout && store.state.value.overlays.showingAbout) aboutFrontRequests.intValue++
    if (command is Command.OpenProjectForm && store.state.value.overlays.projectForm != null) projectFrontRequests.intValue++
    if (command is Command.OpenTaskForm && store.state.value.overlays.taskForm != null) taskFrontRequests.intValue++
    store.run(command)
  }
  AppMenuHandlers.install(
    onQuit = { otherWay -> run(if (otherWay) Command.QuitTheOtherWay else Command.Quit) },
    onAbout = { run(Command.OpenAbout) },
    onSettings = { run(Command.OpenSettings()) },
  )
  val home = Path.of(System.getProperty("user.home"))
  PanePlaceWatch(store.state, hostName, home.toString(), host::directory) { places -> SwingUtilities.invokeLater { run(Command.TerminalPlaces(places)) } }
  val lensLog = LensLog(defaultLensLogPath())
  keyMap(settings.settings.keys).problems.forEach { lensLog.write("settings.json keys: $it") }
  val appLenses = AppLenses(store.state, { host.probe(it)?.foreground }, agentSessions, home, lensLog, run, lensFolders, runs = defaultRunsFolder())
  val popups = appLenses.popups
  runAction = appLenses.actions::run
  val control = if (!launch.throwaway) agentRunControl(store, host, roleFiles, answersAgents, run) else null
  launch.onStarted(store)

  application(exitProcessOnExit = launch.exitProcessOnExit) {
    val state by store.state.collectAsState()
    val popupLenses by popups.popupLenses.collectAsState()
    val userActions by appLenses.actions.listed.collectAsState()
    val keys = remember(state.settings.keys, popupLenses, userActions) { keyMap(state.settings.keys, popupLenses.map { PopupLens(it.id, it.name) }, userActions.map { UserAction(it.id, it.name) }) }
    if (state.quitting) {
      LaunchedEffect(Unit) {
        appLenses.close()
        control?.close()
        saver.close()
        schedulerClock.close()
        schedulerFolder.close()
        layoutFile?.close()
        windowFile?.close()
        exitApplication()
      }
    }
    val otherQuit = quitTheOtherWayLabel(state.settings)
    LaunchedEffect(otherQuit) { QuitMenu.show(otherQuit) }
    val windowHost = remember {
      AppWindowHost(
        terminals = host::session,
        agentIconFiles = agentIconFolder::read,
        onFirstSize = { size ->
          val first = if (savedLayout != null) Command.RestoreWorkspaces(savedLayout, size) else Command.CreateWorkspace(size)
          // Also when looking threw, or the window would stay empty for good.
          serverLooked.whenComplete { _, _ -> SwingUtilities.invokeLater { run(first) } }
        },
        probe = probe,
        alwaysOnTop = launch.throwaway,
        webViewOverlay = webViewOverlay,
        savedWindow = savedWindow,
        onWindowMoved = { windowFile?.changed(it) },
      )
    }
    val menuNames = remember(state) { state.namedWorkspaces().map { it.second } }
    val projectMenu = remember(state.projects, state.currentWorkspace?.project) { ProjectMenu(state.projects.filter { !it.done }.map { it.id to it.title }, state.currentWorkspace?.project?.id) }
    val menuBar = remember(keys, menuNames, projectMenu) { MenuBarContent(appMenuBar(keys, menuNames, projectMenu), run, ::keyShortcutOf) }
    // A popup shows in the main window, so choosing it in another one brings the main window to the front.
    val otherMenuBar = remember(menuBar) {
      menuBar.copy(onAction = { command ->
        if (command is Command.TogglePopup) mainFrontRequests.intValue++
        chosenInAnotherWindow(command, store.state.value.overlays.popupLens)?.let(run)
      })
    }
    CompositionLocalProvider(LocalMenuBar provides menuBar) { AppWindow(state, keys, popupLenses, appLenses, windowHost, mainFrontRequests.intValue, run) }
    CompositionLocalProvider(LocalMenuBar provides otherMenuBar) {
      if (state.overlays.showingAbout) AboutWindow(aboutFrontRequests.intValue, state.theme, run)
      state.overlays.projectForm?.let { ProjectFormWindow(it, state.projectFormStart(it), projectFrontRequests.intValue, keys, otherMenuBar, state.theme, run) }
      state.overlays.taskForm?.let { open ->
        val scheduler = state.scheduler
        // Remembered: a bound reference made anew is a new value, which would redraw the form on every change of the state.
        val problemOf = remember(scheduler.file, scheduler.readFailure) { scheduler::taskFormProblem }
        val commandLine = remember(state.settings) { state.settings::scheduledLine }
        val start = remember(open.base, open.folder, scheduler.file) { state.taskFormStart(open) }
        TaskFormWindow(open, start, problemOf, commandLine, taskFrontRequests.intValue, keys, otherMenuBar, state.theme, run)
      }
      state.overlays.settingsWindow?.let { page ->
        val sidebarLayout by appLenses.sidebar.layout.collectAsState()
        SettingsWindow(
          state.settings, state.settingsLoad, settingsFile.path, settingsFrontRequests.intValue, state.theme, run, keys, sounds, soundFolder, themeFolder,
          state.themeProblem, agentIconFolder.folder, agentFolders, page, sidebarOverride(sidebarLayout), lensFolders.lenses, lensFolders.actions,
        )
      }
    }
  }
}

private fun sidebarOverride(layout: LensLayout?): SidebarOverride? = layout?.let {
  SidebarOverride(if (it.layout == "split") SidebarLayout.SPLIT else SidebarLayout.NESTED, it.lensName)
}

// A file that exists but cannot be read counts as unreadable rather than missing, so that it is never overwritten with the defaults.
private fun loadSettings(file: SettingsFile): LoadedSettings = try {
  SettingsCodec.load(file.read())
} catch (e: IOException) {
  System.err.println("nikol: could not read ${file.path}: $e")
  LoadedSettings(Settings(), SettingsLoad.UNREADABLE)
}

// Left to the first window only: a throwaway window for a benchmark or a test command must not take the socket of the one in use.
private fun agentRunControl(store: AppStore, host: SessionHost, roleFiles: RoleFiles, answers: AtomicBoolean, run: (Command) -> Unit): UnixSocketServer<TerminalId> {
  val service = AgentRunService(
    runsDir = defaultRunsFolder(),
    roleFiles = roleFiles,
    state = { store.state.value },
    run = { command -> SwingUtilities.invokeLater { run(command) } },
    probe = host::probe,
    shellOf = host::shellProcessId,
    parentOf = ProcessPlatform.current::parent,
    clock = MonotonicClock::millis,
  )
  val socket = SocketPlatform.current.socketPath(Path.of(System.getProperty("user.home")))
  val server = UnixSocketServer(socket, admits = service::admits, handle = service::handleFrom)
  thread(name = "nikol-control-start", isDaemon = true) {
    // Opened once the tabs are back: a call that came before would find no tab for its caller and fail, while one that cannot connect waits and is sent again.
    runBlocking { store.state.first { it.workspaces.isNotEmpty() || it.quitting } }
    try {
      if (server.start()) {
        answers.set(true)
      } else {
        System.err.println("nikol: another Nikol answers on $socket; nikol agent goes to that one")
      }
    } catch (e: IOException) {
      System.err.println("nikol: cannot open the socket for nikol agent: ${e.message}")
    }
    // Only the nikol that answers nikol agent: another one's runs are not in this state, and one open for over a week may still wait for a report.
    // Outside the socket's try, and each catching its own failures, so that one cleanup failing leaves the others to run and is not taken for the socket failing to open.
    if (answers.get()) {
      service.removeOldRunFolders()
      defaultResumeScriptFolder().removeOld()
      defaultStartScriptFolder().removeOld()
    }
  }
  return server
}


private fun newShell(command: String?, directory: String?): TerminalProcess {
  val shell = loginShell()
  val argv = if (command != null) ProcessPlatform.current.commandLine(command) else listOf(shell, "-l")
  val home = System.getProperty("user.home")
  val environment = shellEnvironment(System.getenv(), shell)
  return DeferredProcess {
    val server = TerminalServers.current() ?: return@DeferredProcess PtyProcess(argv, environment, directory ?: home, fallbackDirectory = home)
    RemoteProcess(server, argv, environment, directory ?: home, fallbackDirectory = home)
  }
}
