package io.github.mataku.nikol

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.persist.LayoutFile
import io.github.mataku.nikol.persist.LayoutLoad
import io.github.mataku.nikol.persist.defaultLayoutPath
import io.github.mataku.nikol.persist.loadLayout
import io.github.mataku.nikol.process.PtyProcess
import io.github.mataku.nikol.process.localHostName
import io.github.mataku.nikol.session.FileAgentSessions
import io.github.mataku.nikol.session.FileClaudeTasks
import io.github.mataku.nikol.process.loginShell
import io.github.mataku.nikol.session.SessionHost
import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsCodec
import io.github.mataku.nikol.settings.SettingsFile
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.settings.SettingsSaver
import io.github.mataku.nikol.settings.defaultSettingsPath
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.LayoutSaver
import io.github.mataku.nikol.state.TaskWatch
import io.github.mataku.nikol.state.shownPlan
import io.github.mataku.nikol.state.timeline
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import io.github.mataku.nikol.terminal.visibleText
import io.github.mataku.nikol.ui.AwtClipboard
import io.github.mataku.nikol.ui.CloseConfirmation
import io.github.mataku.nikol.ui.LocalTitleBarRegions
import io.github.mataku.nikol.ui.TITLE_BAR_HEIGHT
import io.github.mataku.nikol.ui.TabBar
import io.github.mataku.nikol.ui.TIMELINE_WIDTH
import io.github.mataku.nikol.ui.TimelinePanel
import io.github.mataku.nikol.ui.LatencyProbe
import io.github.mataku.nikol.ui.PasteConfirmation
import io.github.mataku.nikol.ui.SIDEBAR_WIDTH
import io.github.mataku.nikol.ui.SettingsWindow
import io.github.mataku.nikol.ui.ShortcutList
import io.github.mataku.nikol.ui.Sidebar
import io.github.mataku.nikol.ui.TerminalView
import io.github.mataku.nikol.ui.cells
import io.github.mataku.nikol.ui.opaque
import io.github.mataku.nikol.ui.rememberGlyphs
import io.github.mataku.nikol.ui.AppName
import io.github.mataku.nikol.ui.installTitleBar
import io.github.mataku.nikol.ui.terminalInset
import java.awt.Desktop
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.IOException
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

private const val FOREGROUND_WATCH_MILLIS = 1000L
private const val TASK_WATCH_MILLIS = 1000L

fun main() {
  val theme = Theme.DEFAULT
  val command = System.getenv("NIKOL_COMMAND")
  val host = SessionHost(theme) { directory -> newShell(command, directory) }
  host.watchForegrounds(FOREGROUND_WATCH_MILLIS)
  val settingsFile = SettingsFile(defaultSettingsPath())
  val settings = loadSettings(settingsFile)
  val saver = SettingsSaver(settingsFile, settings.load)
  val probe = LatencyProbe.fromEnvironment()
  // A benchmark or a test command runs in a throwaway window, which must neither open the saved workspaces nor replace them.
  val layoutFile = if (command == null && probe == null) defaultLayoutPath().let { LayoutFile(it, loadLayout(it)) } else null
  val savedLayout = layoutFile?.let { (it.load as? LayoutLoad.Loaded)?.layout }?.takeIf { settings.settings.restoreWorkspaces }
  val agentSessions = FileAgentSessions()
  val store = AppStore(host, AwtClipboard(), settings, saver::save, layoutFile ?: LayoutSaver.NONE, agentSessions, localHostName()) {
    SwingUtilities.invokeLater(it)
  }
  val taskWatch = TaskWatch({ store.state.value }, host::probe, agentSessions, FileClaudeTasks()::read) { command ->
    SwingUtilities.invokeLater { store.run(command) }
  }
  thread(name = "task-watch", isDaemon = true) {
    while (true) {
      Thread.sleep(TASK_WATCH_MILLIS)
      // One failed round must not stop the timeline for the rest of the run.
      try {
        taskWatch.check()
      } catch (e: RuntimeException) {
        System.err.println("nikol: could not check the agents' tasks: $e")
      }
    }
  }
  layoutFile?.source = store::snapshot
  val settingsFrontRequests = mutableIntStateOf(0)
  val run: (Command) -> Unit = { command ->
    if (command == Command.OpenSettings && store.state.value.showingSettings) settingsFrontRequests.intValue++
    store.run(command)
  }
  routeAppMenuToCommands(run)

  application {
    val state by store.state.collectAsState()
    if (state.quitting) {
      LaunchedEffect(Unit) {
        saver.close()
        layoutFile?.close()
        exitApplication()
      }
    }
    val title = state.active?.let { state.terminals[it]?.title }?.let(::visibleText)?.ifBlank { null } ?: "Nikol"
    Window(
      onCloseRequest = { run(Command.Quit) },
      title = title,
      state = rememberWindowState(size = DpSize(1050.dp + SIDEBAR_WIDTH, 720.dp)),
      alwaysOnTop = probe != null || command != null,
    ) {
      val installed = remember { installTitleBar(window) }
      val titleBar = installed.height
      var trafficLightsWidth by remember { mutableStateOf(0.dp) }
      LaunchedEffect(installed) {
        withFrameNanos {}
        trafficLightsWidth = installed.trafficLightsWidth()
      }
      val glyphs = rememberGlyphs(state.settings)
      val inset = terminalInset()
      var started by remember { mutableStateOf(false) }
      if (probe != null) LaunchedEffect(Unit) { probe.run(window) { run(Command.Quit) } }
      DisposableEffect(window) {
        val focus = object : WindowAdapter() {
          override fun windowGainedFocus(e: WindowEvent) = run(Command.WindowFocus(true))

          override fun windowLostFocus(e: WindowEvent) = run(Command.WindowFocus(false))
        }
        window.addWindowFocusListener(focus)
        onDispose { window.removeWindowFocusListener(focus) }
      }
      CompositionLocalProvider(LocalTitleBarRegions provides installed.regions) {
        Box(Modifier.fillMaxSize()) {
          Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
            Sidebar(state, theme, run, Modifier.width(SIDEBAR_WIDTH).fillMaxHeight(), topInset = titleBar)
            Column(Modifier.weight(1f).fillMaxHeight()) {
              TabBar(state, theme, run, Modifier.fillMaxWidth().height(if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT))
              Box(
                Modifier
                  .fillMaxWidth()
                  .weight(1f)
                  .onSizeChanged {
                    if (!started) {
                      started = true
                      val size = glyphs.cells(inset).gridFor(it.width, it.height)
                      run(if (savedLayout != null) Command.RestoreWorkspaces(savedLayout, size) else Command.CreateWorkspace(size))
                    }
                  },
              ) {
                val active = state.active
                val session = active?.let(host::session)
                if (session != null) {
                  key(active) {
                    TerminalView(session, glyphs, theme, probe, run, Modifier.fillMaxSize(), takesFocus = !state.showingShortcuts)
                  }
                }
              }
            }
            shownPlan(state.timeline)?.let { plan ->
              TimelinePanel(plan, theme, Modifier.width(TIMELINE_WIDTH).fillMaxHeight(), stripHeight = if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT)
            }
          }
          AppName(titleBar, trafficLightsWidth, theme)
          if (state.showingShortcuts) ShortcutList(theme, run)
        }
      }
      state.pendingPaste?.let { PasteConfirmation(it, theme, run) }
      state.pendingClose?.let { pending ->
        val workspace = state.workspaceOf(pending.tab)
        val tab = workspace?.tabs?.firstOrNull { it.id == pending.tab }
        if (workspace != null && tab != null) CloseConfirmation(state.tabName(workspace, tab), theme, run)
      }
    }
    if (state.showingSettings) {
      SettingsWindow(state.settings, state.settingsLoad, settingsFile.path, settingsFrontRequests.intValue, theme, run)
    }
  }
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
      SwingUtilities.invokeLater { run(Command.Quit) }
    }
  }
  if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
    desktop.setPreferencesHandler { SwingUtilities.invokeLater { run(Command.OpenSettings) } }
  }
}

private fun newShell(command: String?, directory: String?): PtyProcess {
  val shell = loginShell()
  val argv = if (command != null) listOf("/bin/zsh", "-f", "-c", command) else listOf(shell, "-l")
  val home = System.getProperty("user.home")
  return PtyProcess(argv, shellEnvironment(System.getenv(), shell), directory ?: home, fallbackDirectory = home)
}
