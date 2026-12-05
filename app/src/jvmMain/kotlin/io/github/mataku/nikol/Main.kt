package io.github.mataku.nikol

import io.github.mataku.nikol.ui.mac.MenuBarContent
import io.github.mataku.nikol.ui.mac.LocalMenuBar
import io.github.mataku.nikol.state.workspaceName
import io.github.mataku.nikol.chrome.appMenuBar
import io.github.mataku.nikol.ui.keyShortcutOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import io.github.mataku.nikol.git.PanePlaceWatch
import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.mod.ModLog
import io.github.mataku.nikol.mod.app.AppMods
import io.github.mataku.nikol.mod.defaultModLogPath
import io.github.mataku.nikol.webview.WebViewOverlay
import io.github.mataku.nikol.persist.LayoutFile
import io.github.mataku.nikol.persist.LayoutLoad
import io.github.mataku.nikol.persist.defaultLayoutPath
import io.github.mataku.nikol.persist.loadLayout
import io.github.mataku.nikol.process.DeferredProcess
import io.github.mataku.nikol.process.PtyProcess
import io.github.mataku.nikol.process.RemoteProcess
import io.github.mataku.nikol.process.TerminalServers
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.process.localHostName
import io.github.mataku.nikol.session.FileAgentSessions
import io.github.mataku.nikol.process.loginShell
import io.github.mataku.nikol.session.SessionHost
import io.github.mataku.nikol.ui.mac.QuitMenu
import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsCodec
import io.github.mataku.nikol.settings.SettingsFile
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.settings.SettingsSaver
import io.github.mataku.nikol.settings.AgentIconFolder
import io.github.mataku.nikol.settings.ThemeFolder
import io.github.mataku.nikol.settings.defaultConfigDirectory
import io.github.mataku.nikol.settings.defaultSettingsPath
import io.github.mataku.nikol.chrome.quitTheOtherWayLabel
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.LayoutSaver
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import io.github.mataku.nikol.ui.AboutWindow
import io.github.mataku.nikol.sound.platformSounds
import io.github.mataku.nikol.ui.AwtClipboard
import io.github.mataku.nikol.ui.LatencyProbe
import io.github.mataku.nikol.ui.AgentFolders
import io.github.mataku.nikol.ui.SettingsWindow
import io.github.mataku.nikol.ui.SidebarOverride
import io.github.mataku.nikol.mod.ModLayout
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.control.AgentRunService
import io.github.mataku.nikol.control.OrchestratorFolder
import io.github.mataku.nikol.control.defaultResumeScriptFolder
import io.github.mataku.nikol.control.defaultStartScriptFolder
import io.github.mataku.nikol.control.RoleFiles
import io.github.mataku.nikol.control.RunFolders
import io.github.mataku.nikol.control.CliLink
import io.github.mataku.nikol.control.defaultRunsFolder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import io.github.mataku.nikol.control.SocketPlatform
import io.github.mataku.nikol.control.UnixSocketServer
import io.github.mataku.nikol.process.ProcessPlatform
import io.github.mataku.nikol.delegation.MonotonicClock
import java.awt.Desktop
import java.io.IOException
import kotlin.concurrent.thread
import java.nio.file.Path
import javax.swing.SwingUtilities

private const val FOREGROUND_WATCH_MILLIS = 1000L

fun main() {
  val webViewOverlay = WebViewOverlay.of(System.getenv("NIKOL_WEBVIEW_OVERLAY"))
  // Set before the first window: Compose reads it once, when it makes its first popup layer.
  if (webViewOverlay == WebViewOverlay.WINDOW) System.setProperty("compose.layers.type", "WINDOW")
  val command = System.getenv("NIKOL_COMMAND")
  val host = SessionHost(Theme.DEFAULT, TerminalServers) { directory -> newShell(command, directory) }
  host.watchForegrounds(FOREGROUND_WATCH_MILLIS)
  // Looked for off the UI thread before the first tab: restoring asks the server which programs it kept, and a server busy after a quit that kept them is waited for.
  val serverLooked = CompletableFuture.runAsync({ TerminalServers.current() }, { thread(name = "terminal-server-look", isDaemon = true) { it.run() } })
  val settingsFile = SettingsFile(defaultSettingsPath())
  val settings = loadSettings(settingsFile)
  val saver = SettingsSaver(settingsFile, settings.load)
  val probe = LatencyProbe.fromEnvironment()
  // A benchmark or a test command runs in a throwaway window, which must neither open the saved workspaces nor replace them.
  val layoutFile = if (command == null && probe == null) defaultLayoutPath().let { LayoutFile(it, loadLayout(it)) } else null
  val savedLayout = layoutFile?.let { (it.load as? LayoutLoad.Loaded)?.layout }?.takeIf { settings.settings.restoreWorkspaces }
  // Without a layout to restore no tab comes back to kept programs, which would otherwise run unseen until the next quit.
  if (layoutFile != null && savedLayout == null) thread(name = "nikol-discard-kept", isDaemon = true) { host.discard(host.kept().running) }
  val agentSessions = FileAgentSessions()
  val soundFolder = defaultConfigDirectory().resolve("sounds")
  val sounds = platformSounds(soundFolder)
  val themeFolder = ThemeFolder(defaultConfigDirectory().resolve("themes"))
  val agentIconFolder = AgentIconFolder(defaultConfigDirectory().resolve("icons"))
  val roleFiles = RoleFiles(defaultConfigDirectory().resolve("roles"))
  val orchestratorFolder = defaultLayoutPath().parent.resolve("orchestrator")
  val hostName = localHostName()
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
  ) {
    SwingUtilities.invokeLater(it)
  }
  layoutFile?.source = store::snapshot
  val answersAgents = AtomicBoolean(false)
  val agentFolders = AgentFolders(roleFiles.folder, orchestratorFolder, RunFolders(defaultRunsFolder(), { store.state.value }, answersAgents::get), CliLink.current.command())
  val settingsFrontRequests = mutableIntStateOf(0)
  val aboutFrontRequests = mutableIntStateOf(0)
  val run: (Command) -> Unit = { command ->
    if (command is Command.OpenSettings && store.state.value.overlays.showingSettings) settingsFrontRequests.intValue++
    if (command == Command.OpenAbout && store.state.value.overlays.showingAbout) aboutFrontRequests.intValue++
    store.run(command)
  }
  routeAppMenuToCommands(run)
  val home = Path.of(System.getProperty("user.home"))
  PanePlaceWatch(store.state, hostName, home.toString()) { places -> SwingUtilities.invokeLater { run(Command.TerminalPlaces(places)) } }
  val modLog = ModLog(defaultModLogPath())
  keyMap(settings.settings.keys).problems.forEach { modLog.write("settings.json keys: $it") }
  val appMods = AppMods(store.state, { host.probe(it)?.foreground }, agentSessions, home, modLog, run)
  val popups = appMods.popups
  val control = if (command == null && probe == null) agentRunControl(store, host, roleFiles, answersAgents, run) else null

  application {
    val state by store.state.collectAsState()
    val popupMods by popups.popupMods.collectAsState()
    val keys = remember(state.settings.keys, popupMods) { keyMap(state.settings.keys, popupMods.map { PopupMod(it.id, it.name) }) }
    if (state.quitting) {
      LaunchedEffect(Unit) {
        appMods.close()
        control?.close()
        saver.close()
        layoutFile?.close()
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
        alwaysOnTop = probe != null || command != null,
        webViewOverlay = webViewOverlay,
      )
    }
    val menuNames = remember(state) { state.workspaces.map(state::workspaceName) }
    val menuBar = remember(keys, menuNames) { MenuBarContent(appMenuBar(keys, menuNames), run, ::keyShortcutOf) }
    CompositionLocalProvider(LocalMenuBar provides menuBar) {
      AppWindow(state, keys, popupMods, appMods, windowHost, run)
      if (state.overlays.showingAbout) AboutWindow(aboutFrontRequests.intValue, state.theme, run)
      if (state.overlays.showingSettings) {
        val sidebarLayout by appMods.sidebar.layout.collectAsState()
        SettingsWindow(
          state.settings, state.settingsLoad, settingsFile.path, settingsFrontRequests.intValue, state.theme, run, keys, sounds, soundFolder, themeFolder,
          state.themeProblem, agentIconFolder.folder, agentFolders, state.overlays.settingsPage, sidebarOverride(sidebarLayout),
        )
      }
    }
  }
}

private fun sidebarOverride(layout: ModLayout?): SidebarOverride? = layout?.let {
  SidebarOverride(if (it.layout == "nested") SidebarLayout.NESTED else SidebarLayout.SPLIT, it.modName)
}

// A file that exists but cannot be read counts as unreadable rather than missing, so that it is never overwritten with the defaults.
private fun loadSettings(file: SettingsFile): LoadedSettings = try {
  SettingsCodec.load(file.read())
} catch (e: IOException) {
  System.err.println("nikol: could not read ${file.path}: $e")
  LoadedSettings(Settings(), SettingsLoad.UNREADABLE)
}

// Without a quit handler, Cmd+Q and the app menu may end the JVM directly and skip app.quit, which closes the shells first.
private fun routeAppMenuToCommands(run: (Command) -> Unit) {
  if (!Desktop.isDesktopSupported()) return
  val desktop = Desktop.getDesktop()
  if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
    desktop.setQuitHandler { _, response ->
      response.cancelQuit()
      val otherWay = QuitMenu.optionHeld()
      SwingUtilities.invokeLater { run(if (otherWay) Command.QuitTheOtherWay else Command.Quit) }
    }
  }
  if (desktop.isSupported(Desktop.Action.APP_ABOUT)) {
    desktop.setAboutHandler { SwingUtilities.invokeLater { run(Command.OpenAbout) } }
  }
  if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
    desktop.setPreferencesHandler { SwingUtilities.invokeLater { run(Command.OpenSettings()) } }
  }
}

// Left to the first window only: a throwaway window for a benchmark or a test command must not take the socket of the one in use.
private fun agentRunControl(store: AppStore, host: SessionHost, roleFiles: RoleFiles, answers: AtomicBoolean, run: (Command) -> Unit): UnixSocketServer<TerminalId> {
  val service = AgentRunService(
    runsDir = defaultRunsFolder(),
    roleFiles = roleFiles,
    state = { store.state.value },
    run = { command -> SwingUtilities.invokeLater { run(command) } },
    probe = host::probe,
    parentOf = ProcessPlatform.current::parent,
    clock = MonotonicClock::millis,
  )
  val socket = SocketPlatform.current.socketPath(Path.of(System.getProperty("user.home")))
  val server = UnixSocketServer(socket, admits = service::admits, handle = service::handleFrom)
  thread(name = "nikol-control-start", isDaemon = true) {
    // Opened once the tabs are back: a call that came before would find no tab for its caller and fail, while one that cannot connect waits and is sent again.
    while (store.state.value.workspaces.isEmpty() && !store.state.value.quitting) Thread.sleep(CONTROL_START_POLL_MILLIS)
    try {
      // Only the nikol that answers nikol agent: another one's runs are not in this state, and one open for over a week may still wait for a report.
      if (server.start()) {
        answers.set(true)
        service.removeOldRunFolders()
        defaultResumeScriptFolder().removeOld()
        defaultStartScriptFolder().removeOld()
      } else {
        System.err.println("nikol: another nikol answers on $socket; nikol agent goes to that one")
      }
    } catch (e: IOException) {
      System.err.println("nikol: cannot open the socket for nikol agent: ${e.message}")
    }
  }
  return server
}

private const val CONTROL_START_POLL_MILLIS = 50L

private fun newShell(command: String?, directory: String?): TerminalProcess {
  val shell = loginShell()
  val argv = if (command != null) listOf("/bin/zsh", "-f", "-c", command) else listOf(shell, "-l")
  val home = System.getProperty("user.home")
  val environment = shellEnvironment(System.getenv(), shell)
  return DeferredProcess {
    val server = TerminalServers.current() ?: return@DeferredProcess PtyProcess(argv, environment, directory ?: home, fallbackDirectory = home)
    RemoteProcess(server, argv, environment, directory ?: home, fallbackDirectory = home)
  }
}
