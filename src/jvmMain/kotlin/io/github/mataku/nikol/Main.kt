package io.github.mataku.nikol

import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.rememberUpdatedState
import io.github.mataku.nikol.ui.widthDp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.git.PanePlaceWatch
import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.process.loginPath
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.mod.DockBadges
import io.github.mataku.nikol.mod.ModFiles
import io.github.mataku.nikol.mod.taskbarDockBadge
import io.github.mataku.nikol.mod.ModLog
import io.github.mataku.nikol.mod.defaultModLogPath
import io.github.mataku.nikol.mod.defaultBundledModsPath
import io.github.mataku.nikol.mod.installBundledMods
import io.github.mataku.nikol.mod.ModRuntime
import io.github.mataku.nikol.mod.ModSlot
import io.github.mataku.nikol.ui.LocalModTerminal
import io.github.mataku.nikol.ui.LocalModWebView
import io.github.mataku.nikol.ui.mac.MacWebView
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.webview.WebViewOverlay
import io.github.mataku.nikol.webview.coverWebViews
import io.github.mataku.nikol.mod.app.ModTerminals
import io.github.mataku.nikol.mod.defaultModDataPath
import io.github.mataku.nikol.mod.ModData
import io.github.mataku.nikol.mod.SideModView
import io.github.mataku.nikol.mod.SideMods
import io.github.mataku.nikol.mod.app.ModSessions
import io.github.mataku.nikol.mod.app.modCommand
import io.github.mataku.nikol.mod.app.modState
import io.github.mataku.nikol.persist.LayoutFile
import io.github.mataku.nikol.persist.LayoutLoad
import io.github.mataku.nikol.persist.defaultLayoutPath
import io.github.mataku.nikol.persist.loadLayout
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
import io.github.mataku.nikol.state.workerTitle
import io.github.mataku.nikol.chrome.agentIconSvgs
import io.github.mataku.nikol.chrome.findBarModel
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacContextMenuRepresentation
import io.github.mataku.nikol.chrome.sidebarModel
import io.github.mataku.nikol.chrome.tabBarModel
import io.github.mataku.nikol.chrome.splitModel
import io.github.mataku.nikol.state.MINIMUM_PANE
import io.github.mataku.nikol.state.SplitNode
import io.github.mataku.nikol.ui.PANE_HEADER_HEIGHT
import io.github.mataku.nikol.ui.PaneHeader
import io.github.mataku.nikol.ui.PaneMinimum
import io.github.mataku.nikol.ui.SplitView
import io.github.mataku.nikol.state.workspaceOf
import io.github.mataku.nikol.state.workersOf
import io.github.mataku.nikol.state.waitingDockCount
import io.github.mataku.nikol.state.tabName
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.LayoutSaver
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import io.github.mataku.nikol.terminal.visibleText
import io.github.mataku.nikol.ui.AboutWindow
import io.github.mataku.nikol.ui.WindowAppearance
import io.github.mataku.nikol.ui.FooterView
import io.github.mataku.nikol.ui.HeaderButton
import io.github.mataku.nikol.mod.ListedMod
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.ui.crossfadeOnChange
import io.github.mataku.nikol.ui.FindBar
import io.github.mataku.nikol.ui.Spacing
import io.github.mataku.nikol.ui.NoticeStack
import io.github.mataku.nikol.ui.WorkerPopup
import io.github.mataku.nikol.sound.platformSounds
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import io.github.mataku.nikol.ui.ModPanelView
import io.github.mataku.nikol.ui.ModPopupView
import io.github.mataku.nikol.ui.AwtClipboard
import io.github.mataku.nikol.ui.CloseConfirmation
import io.github.mataku.nikol.ui.closeQuestion
import io.github.mataku.nikol.state.panesOf
import io.github.mataku.nikol.state.closingAgents
import io.github.mataku.nikol.ui.LocalAgentIcons
import io.github.mataku.nikol.ui.rememberAgentIcons
import io.github.mataku.nikol.ui.LocalInterfaceText
import io.github.mataku.nikol.ui.LocalTitleBarRegions
import io.github.mataku.nikol.ui.rememberInterfaceText
import io.github.mataku.nikol.ui.TITLE_BAR_HEIGHT
import io.github.mataku.nikol.ui.TabBar
import io.github.mataku.nikol.ui.LatencyProbe
import io.github.mataku.nikol.ui.PasteConfirmation
import io.github.mataku.nikol.ui.PANE_HANDLE_WIDTH
import io.github.mataku.nikol.ui.PaneHandle
import io.github.mataku.nikol.chrome.PaneWants
import io.github.mataku.nikol.chrome.PANEL_MOD_DEFAULT_WIDTH
import io.github.mataku.nikol.chrome.PANEL_MOD_WIDTHS
import io.github.mataku.nikol.chrome.SIDE_MOD_WIDTHS
import io.github.mataku.nikol.chrome.SIDEBAR_WIDTHS
import io.github.mataku.nikol.chrome.draggedWidth
import io.github.mataku.nikol.chrome.sizes
import io.github.mataku.nikol.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.ui.AgentFolders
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
import io.github.mataku.nikol.control.AgentRunService
import io.github.mataku.nikol.control.OrchestratorFolder
import io.github.mataku.nikol.control.defaultResumeScriptFolder
import io.github.mataku.nikol.control.defaultStartScriptFolder
import io.github.mataku.nikol.control.RoleFiles
import io.github.mataku.nikol.control.RunFolders
import io.github.mataku.nikol.control.CliLink
import io.github.mataku.nikol.control.defaultRunsFolder
import java.util.concurrent.atomic.AtomicBoolean
import io.github.mataku.nikol.control.SocketPlatform
import io.github.mataku.nikol.control.UnixSocketServer
import io.github.mataku.nikol.process.ProcessPlatform
import io.github.mataku.nikol.delegation.MonotonicClock
import java.awt.Desktop
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import java.nio.file.Path
import javax.swing.SwingUtilities

private const val FOREGROUND_WATCH_MILLIS = 1000L
private const val SPLIT_BORDER_ALPHA = 0.12f
private val FIND_INSET = PaddingValues(Spacing.s)

private val FIND_OVER_WORKER = PaddingValues(top = Spacing.xl + Spacing.grid(10), end = Spacing.xl + Spacing.s)

fun main() {
  val webViewOverlay = WebViewOverlay.of(System.getenv("NIKOL_WEBVIEW_OVERLAY"))
  // Set before the first window: Compose reads it once, when it makes its first popup layer.
  if (webViewOverlay == WebViewOverlay.WINDOW) System.setProperty("compose.layers.type", "WINDOW")
  val command = System.getenv("NIKOL_COMMAND")
  val host = SessionHost(Theme.DEFAULT, TerminalServers) { directory -> newShell(command, directory) }
  host.watchForegrounds(FOREGROUND_WATCH_MILLIS)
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
  // One copy of the state for every mod, since finding agents' sessions keeps a cache that is not shared across threads.
  val modStateThread = Executors.newSingleThreadExecutor { Thread(it, "nikol-mod-state").apply { isDaemon = true } }
  val modStateScope = CoroutineScope(modStateThread.asCoroutineDispatcher())
  // Filled once the popup runtime exists, which itself reads these states.
  val popupList = MutableStateFlow<List<PopupMod>>(emptyList())
  // Built apart from the state, which changes with every turn of a title spinner while the keys rarely do.
  val modKeys = combine(store.state.map { it.settings.keys }.distinctUntilChanged(), popupList) { keys, popupMods -> keyMap(keys, popupMods) }
  val modStates = ModSessions({ host.probe(it)?.foreground }, agentSessions).let { sessions ->
    combine(store.state, modKeys) { state, keys ->
      sessions.retain(state.terminals.keys)
      modState(state, keys, sessions::sessionOf)
    }
  }.shareIn(modStateScope, SharingStarted.Eagerly, replay = 1)
  val execEnvironment by lazy {
    System.getenv() + ("PATH" to loginPath(loginShell(), System.getenv("PATH").orEmpty(), onFallback = { modLog.write("exec: $it") }))
  }
  // Read ahead of the first popup, whose first program would otherwise wait on the login shell.
  thread(name = "nikol-login-path", isDaemon = true) { execEnvironment }
  val bundledMods = defaultBundledModsPath().also { installBundledMods(it, modLog::write) }
  val modData = ModData(defaultModDataPath())
  val modTerminals = ModTerminals { store.state.value.theme }
  fun modRuntime(slot: ModSlot, selected: Flow<String?>? = null, only: String? = null, shown: Flow<Boolean>? = null) = ModRuntime(
    modsDir = defaultConfigDirectory().resolve("mods"),
    files = ModFiles(home),
    states = modStates,
    runCommand = { name, args -> modCommand(name, args)?.let { command -> SwingUtilities.invokeLater { run(command) } } },
    log = modLog::write,
    slot = slot,
    selected = selected,
    execEnvironment = { execEnvironment },
    bundledDir = bundledMods,
    only = only,
    data = modData,
    shown = shown,
    terminals = modTerminals,
  )
  val mods = modRuntime(ModSlot.RIGHT).apply { start() }
  val popups = modRuntime(ModSlot.POPUP, store.state.map { it.overlays.popupMod }).apply { start() }
  val footer = modRuntime(ModSlot.FOOTER).apply { start() }
  val sides = SideMods(mods.sideMods) { id -> modRuntime(ModSlot.SIDE, only = id, shown = store.state.map { it.sideMod == id }) }
  val dockBadges = DockBadges(
    combine(mods.dockBadge, popups.dockBadge, footer.dockBadge, sides.dockBadges, store.state.map { it.waitingDockCount }.distinctUntilChanged()) { right, popup, foot, side, waiting ->
      listOf(right, popup, foot, waiting) + side
    },
    taskbarDockBadge(),
  )
  modStateScope.launch { popups.popupMods.collect { listed -> popupList.value = listed.map { PopupMod(it.id, it.name) } } }
  val control = if (command == null && probe == null) agentRunControl(store, host, roleFiles, answersAgents, run) else null

  application {
    val state by store.state.collectAsState()
    val theme = state.theme
    val modPanel by mods.panel.collectAsState()
    val footerPanel by footer.panel.collectAsState()
    val popupPanel by popups.panel.collectAsState()
    val popupMods by popups.popupMods.collectAsState()
    val sideMods by sides.views.collectAsState()
    val keys = remember(state.settings.keys, popupMods) { keyMap(state.settings.keys, popupMods.map { PopupMod(it.id, it.name) }) }
    if (state.quitting) {
      LaunchedEffect(Unit) {
        mods.close()
        popups.close()
        footer.close()
        sides.close()
        dockBadges.close()
        modTerminals.close()
        control?.close()
        saver.close()
        layoutFile?.close()
        exitApplication()
      }
    }
    val keepsOnQuit = state.settings.keepProgramsOnQuit
    val restores = state.settings.restoreWorkspaces
    LaunchedEffect(keepsOnQuit, restores) {
      QuitMenu.show(
        when {
          !restores -> null
          keepsOnQuit -> "Quit Nikol and End All Programs"
          else -> "Quit Nikol and Keep Programs Running"
        },
      )
    }
    val sidebar = remember(state) { state.sidebarModel() }
    val tabBar = remember(state) { state.tabBarModel() }
    val findBar = remember(state) { findBarModel(state) }
    val title = state.active?.let { state.terminals[it]?.title }?.let(::visibleText)?.ifBlank { null } ?: "Nikol"
    Window(
      onCloseRequest = { run(Command.Quit) },
      title = title,
      state = rememberWindowState(size = DpSize(1050.dp + SIDEBAR_DEFAULT_WIDTH.dp, 720.dp)),
      alwaysOnTop = probe != null || command != null,
    ) {
      val installed = remember { installTitleBar(window) }
      val webViewsCovered = state.overlays.coverWebViews()
      // Kept while the cover does not change, so that a new lambda does not recompose the panels on every change of the state.
      val webView: @Composable (ModNode.WebView, Modifier) -> Unit = remember(window, webViewsCovered) {
        { node, modifier -> MacWebView(window, node.url, node.colorScheme, webViewsCovered, webViewOverlay, modifier) }
      }
      WindowAppearance(window, theme.isDark)
      // Read inside the window: Compose provides the system theme to each window's content and not to the application scope.
      val systemDark = isSystemInDarkTheme()
      LaunchedEffect(systemDark) { run(Command.SystemAppearance(systemDark)) }
      val titleBar = installed.height
      var trafficLightsWidth by remember { mutableStateOf(0.dp) }
      LaunchedEffect(installed) {
        withFrameNanos {}
        trafficLightsWidth = installed.trafficLightsWidth()
      }
      var popupBounds by remember { mutableStateOf<Rect?>(null) }
      var popupButtons by remember { mutableStateOf(emptyMap<String, Rect>()) }
      val glyphs = rememberGlyphs(state.settings)
      val inset = terminalInset()
      var started by remember { mutableStateOf(false) }
      var agentIconFiles by remember { mutableStateOf(emptyMap<String, String>()) }
      LaunchedEffect(state.overlays.showingSettings) { agentIconFiles = withContext(Dispatchers.IO) { agentIconFolder.read() } }
      val agentIconSvgs = remember(agentIconFiles, theme.isDark) { agentIconSvgs(agentIconFiles, theme.isDark) }
      if (probe != null) LaunchedEffect(Unit) { probe.run(window) { run(Command.Quit) } }
      DisposableEffect(window) {
        val focus = object : WindowAdapter() {
          override fun windowGainedFocus(e: WindowEvent) = run(Command.WindowFocus(true))

          override fun windowLostFocus(e: WindowEvent) = run(Command.WindowFocus(false))
        }
        window.addWindowFocusListener(focus)
        onDispose { window.removeWindowFocusListener(focus) }
      }
      val contextMenu = remember(theme) { MacContextMenuRepresentation(MacColors.from(theme)) }
      val density = LocalDensity.current
      val shownSide = sideMods.firstOrNull { it.id == state.sideMod }?.takeIf { it.panel?.isShown == true }
      val shownPanel = modPanel?.takeIf { it.isShown && !state.panelHidden }
      val wants by rememberUpdatedState(
        PaneWants(state.sidebarWidth, shownSide?.let { state.sideModWidths[it.id] ?: it.width }, shownPanel?.let { state.panelModWidth ?: PANEL_MOD_DEFAULT_WIDTH }),
      )
      val shownSideId by rememberUpdatedState(shownSide?.id)
      // Read only in layout and in the drag's callbacks, never here: a read in composition would recompose the whole window on each frame of a drag or a window resize.
      val windowWidth = remember { mutableStateOf<Int?>(null) }
      val draggedSidebar = remember { mutableStateOf<Int?>(null) }
      val draggedSide = remember { mutableStateOf<Int?>(null) }
      val draggedPanel = remember { mutableStateOf<Int?>(null) }
      // A pane that closes or changes in the middle of a drag gets no end of the drag, and its dragged width would go to the next pane opened there.
      LaunchedEffect(shownSide?.id) { draggedSide.value = null }
      LaunchedEffect(shownPanel != null) { draggedPanel.value = null }
      // Made once: a new function on each recomposition would make the panes' modifiers unequal and stop Compose from skipping them.
      val paneSizes = remember {
        { PaneWants(draggedSidebar.value ?: wants.sidebar, wants.side?.let { draggedSide.value ?: it }, wants.panel?.let { draggedPanel.value ?: it }).sizes(windowWidth.value) }
      }
      val sidebarWidthNow = remember { { paneSizes().sidebar } }
      val sideWidthNow = remember { { paneSizes().side } }
      val panelWidthNow = remember { { paneSizes().panel } }
      CompositionLocalProvider(
        LocalTitleBarRegions provides installed.regions,
        LocalInterfaceText provides rememberInterfaceText(state.settings),
        LocalAgentIcons provides rememberAgentIcons(agentIconSvgs),
        LocalContextMenuRepresentation provides contextMenu,
      ) {
        Box(Modifier.fillMaxSize().onSizeChanged { windowWidth.value = with(density) { it.width.toDp().value.toInt() } }.crossfadeOnChange(theme).closesPopupOnClickOutside(state.overlays.popupMod != null, { listOfNotNull(popupBounds) + popupButtons.values }) { run(Command.ClosePopup) }) {
          Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
            Sidebar(sidebar, theme, run, Modifier.widthDp(sidebarWidthNow).fillMaxHeight(), topInset = titleBar)
            Column(Modifier.weight(1f).fillMaxHeight()) {
              TabBar(
                tabBar,
                theme,
                run,
                Modifier.fillMaxWidth().height(if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT),
                buttons = headerButtons(popupMods, modPanel, sideMods, state),
                onButtonBounds = { id, rect -> popupButtons = if (rect == null) popupButtons - id else popupButtons + (id to rect) },
              )
              Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                  Box(
                    Modifier
                      .fillMaxWidth()
                      .weight(1f)
                      .onSizeChanged {
                        if (!started) {
                          started = true
                          val size = glyphs.cells(inset).gridFor(it.width, it.height - with(density) { PANE_HEADER_HEIGHT.roundToPx() })
                          run(if (savedLayout != null) Command.RestoreWorkspaces(savedLayout, size) else Command.CreateWorkspace(size))
                        }
                      },
                  ) {
                    val workspace = state.currentWorkspace
                    val worker = state.shownWorkerTab
                    val takesFocus = !state.overlays.showingShortcuts && !state.overlays.showingNewTabMenu && state.overlays.popupMod == null && findBar == null &&
                      state.overlays.renamingWorkspace == null
                    val splitModel = state.splitModel()
                    // The pane lambda below captures only these values, not state: a lambda that captured state would be new on every change of it, and
                    // SplitView would then recompose and lay out every pane each time an agent's title turns.
                    val workerTitle = worker?.let { shown -> workspace?.let { state.workerTitle(it, shown) } }
                    val findTerminal = state.overlays.find?.terminal
                    if (splitModel != null) {
                      val split = splitModel.root is SplitNode.Branch
                      val cells = glyphs.cells(inset)
                      val minimum = PaneMinimum(MINIMUM_PANE.cols * cells.width + 2 * cells.inset, MINIMUM_PANE.rows * cells.height + 2 * cells.inset)
                      SplitView(
                        splitModel,
                        Color(opaque(theme.foreground)).copy(alpha = SPLIT_BORDER_ALPHA),
                        minimum,
                        onResize = { path, ratio -> run(Command.ResizeSplit(splitModel.focused, path, ratio)) },
                        Modifier.fillMaxSize(),
                      ) { tab, terminal, header, focusedPane, modifier ->
                        Column(modifier) {
                          PaneHeader(header, theme, dimmed = split && !focusedPane, onFocus = { run(Command.SelectTab(tab)) }, onClose = { run(Command.CloseTab(tab)) })
                          Box(Modifier.fillMaxWidth().weight(1f)) {
                            host.session(terminal)?.let { session ->
                              key(terminal) {
                                TerminalView(
                                  session, glyphs, theme, if (focusedPane) probe else null, run, Modifier.fillMaxSize(),
                                  takesFocus = takesFocus && worker == null && focusedPane,
                                  keyMap = keys,
                                  focusedPane = focusedPane,
                                  dimmed = split && !focusedPane,
                                  onFocusPane = { run(Command.SelectTab(tab)) },
                                )
                              }
                            }
                            if (focusedPane) {
                              val workerSession = worker?.terminal?.let(host::session)
                              if (workerTitle != null && worker != null && workerSession != null) {
                                WorkerPopup(workerTitle, theme, run) { popup ->
                                  key(worker.terminal) { TerminalView(workerSession, glyphs, theme, null, run, popup, takesFocus = takesFocus, keyMap = keys) }
                                }
                              }
                              findBar?.let { model ->
                                key(findTerminal) {
                                  FindBar(model, theme, keys, run, Modifier.align(Alignment.TopEnd).padding(if (model.overWorker) FIND_OVER_WORKER else FIND_INSET))
                                }
                              }
                            }
                          }
                        }
                      }
                    }
                    NoticeStack(state.notices, state.windowFocused, theme, run, Modifier.align(Alignment.BottomEnd).padding(12.dp))
                  }
                  footerPanel?.let { panel -> FooterView(panel, theme, footer::click) }
                }
                sideMods.firstOrNull { it.id == state.sideMod }?.let { side ->
                  side.panel?.takeIf { it.isShown }?.let { panel ->
                    val terminal: @Composable (String, Modifier) -> Unit = { id, modifier ->
                    modTerminals.session(side.id, id)?.let { session ->
                      key(session) { TerminalView(session, glyphs, theme, null, run, modifier, takesFocus = false, keyMap = keys) }
                    }
                  }
                  // Keyed by the mod, so that the next side mod shown never takes over the page of the one before.
                  key(side.id) {
                    CompositionLocalProvider(LocalModTerminal provides terminal, LocalModWebView provides webView) {
                      ModPanelView(panel, theme, { id -> sides.click(side.id, id) }, Modifier.widthDp(sideWidthNow).fillMaxHeight())
                    }
                  }
                  }
                }
              }
            }
            modPanel?.takeIf { it.isShown && !state.panelHidden }?.let { panel ->
              CompositionLocalProvider(LocalModWebView provides webView) {
                ModPanelView(panel, theme, mods::click, Modifier.widthDp(panelWidthNow).fillMaxHeight(), topInset = titleBar)
              }
            }
          }
          // Below the title bar: the strip above moves the window when dragged.
          val handle = Modifier.padding(top = if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT).width(PANE_HANDLE_WIDTH).fillMaxHeight()
          PaneHandle(
            sidebarWidthNow,
            growsLeft = false,
            onResize = { draggedSidebar.value = draggedWidth(it, SIDEBAR_WIDTHS, windowWidth.value, paneSizes().let { s -> s.side + s.panel }) },
            onRelease = {
              draggedSidebar.value?.let { run(Command.SetSidebarWidth(it)) }
              draggedSidebar.value = null
            },
            handle.offset { IntOffset((sidebarWidthNow().dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
          )
          if (shownSide != null) {
            PaneHandle(
              sideWidthNow,
              growsLeft = true,
              onResize = { draggedSide.value = draggedWidth(it, SIDE_MOD_WIDTHS, windowWidth.value, paneSizes().let { s -> s.sidebar + s.panel }) },
              onRelease = {
                val id = shownSideId
                draggedSide.value?.let { width -> if (id != null) run(Command.SetSideModWidth(id, width)) }
                draggedSide.value = null
              },
              Modifier.align(Alignment.TopEnd).then(handle).offset { IntOffset(-(paneSizes().let { it.side + it.panel }.dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
            )
          }
          if (shownPanel != null) {
            PaneHandle(
              panelWidthNow,
              growsLeft = true,
              onResize = { draggedPanel.value = draggedWidth(it, PANEL_MOD_WIDTHS, windowWidth.value, paneSizes().let { s -> s.sidebar + s.side }) },
              onRelease = {
                draggedPanel.value?.let { run(Command.SetPanelModWidth(it)) }
                draggedPanel.value = null
              },
              Modifier.align(Alignment.TopEnd).then(handle).offset { IntOffset(-(panelWidthNow().dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
            )
          }
          AppName(titleBar, trafficLightsWidth, theme)
          state.overlays.popupMod?.let { id ->
            ModPopupView(id, popupPanel?.takeIf { it.id == id }, theme, keys, run, popups::click, popups::key, { popupBounds = it }, titleBar)
          }
          if (state.overlays.showingShortcuts) ShortcutList(keys, theme, run)
        }
      }
      state.overlays.pendingPaste?.let { PasteConfirmation(it, run) }
      state.overlays.pendingClose?.let { pending ->
        val workspace = state.workspaceOf(pending.tab)
        val tab = workspace?.tabs?.firstOrNull { it.id == pending.tab }
        if (workspace != null && tab != null) {
          val panes = workspace.panesOf(tab.id).size
          val closing = state.closingAgents(tab.id, pending.wholeTab)
          val question = closeQuestion(
            state.tabName(workspace, tab),
            closing.workers,
            pane = panes > 1 && !pending.wholeTab,
            otherPanes = if (pending.wholeTab) panes - 1 else 0,
            agentPanes = closing.panes,
          )
          CloseConfirmation(tab.id, question, run)
        }
      }
    }
    if (state.overlays.showingAbout) AboutWindow(aboutFrontRequests.intValue, theme, run)
    if (state.overlays.showingSettings) {
      SettingsWindow(state.settings, state.settingsLoad, settingsFile.path, settingsFrontRequests.intValue, theme, run, keys, sounds, soundFolder, themeFolder, state.themeProblem, agentIconFolder.folder, agentFolders, state.overlays.settingsPage)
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
private fun agentRunControl(store: AppStore, host: SessionHost, roleFiles: RoleFiles, answers: AtomicBoolean, run: (Command) -> Unit): UnixSocketServer {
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
  val server = UnixSocketServer(socket, admits = service::admits, handle = service::handle)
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
  val server = TerminalServers.current() ?: return PtyProcess(argv, environment, directory ?: home, fallbackDirectory = home)
  return RemoteProcess(server, argv, environment, directory ?: home, fallbackDirectory = home)
}

// Watched before anything under it sees the press, and left unconsumed, so that a click outside the popup also does what it would have done.
// A popup's header button is left out too: closing on its press and then toggling on its click would open the popup again.
private fun Modifier.closesPopupOnClickOutside(open: Boolean, bounds: () -> List<Rect>, close: () -> Unit): Modifier =
  if (!open) this else pointerInput(Unit) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val position = event.changes.firstOrNull()?.position ?: continue
        if (event.type == PointerEventType.Press && bounds().none { it.contains(position) }) close()
      }
    }
  }

// Ordered by the mods' folder names, as the mods folder lists them.
private fun headerButtons(popups: List<ListedMod>, panel: ModPanel?, sides: List<SideModView>, state: AppState): List<HeaderButton> = buildList {
  popups.forEach { mod -> mod.button?.let { add(HeaderButton(mod.id, it, state.overlays.popupMod == mod.id, Command.TogglePopup(mod.id), isPopup = true)) } }
  panel?.takeIf { it.id.isNotEmpty() }?.button?.let { add(HeaderButton(panel.id, it, !state.panelHidden && panel.isShown, Command.TogglePanel, isPopup = false)) }
  sides.forEach { side -> side.button?.let { add(HeaderButton(side.id, it, state.sideMod == side.id, Command.ToggleSide(side.id), isPopup = false, badge = side.badge)) } }
}.sortedBy { it.id }
