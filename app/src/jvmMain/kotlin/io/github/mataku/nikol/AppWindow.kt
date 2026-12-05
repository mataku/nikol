package io.github.mataku.nikol

import io.github.mataku.nikol.ui.mac.AppMenuBar
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.chrome.PANEL_MOD_DEFAULT_WIDTH
import io.github.mataku.nikol.chrome.PaneWants
import io.github.mataku.nikol.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.chrome.agentIconSvgs
import io.github.mataku.nikol.chrome.findBarModel
import io.github.mataku.nikol.chrome.splitModel
import io.github.mataku.nikol.chrome.TabBarModel
import io.github.mataku.nikol.chrome.tabBarModel
import io.github.mataku.nikol.chrome.terminalTakesFocus
import io.github.mataku.nikol.chrome.windowTitle
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.mod.ListedMod
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.SideModView
import io.github.mataku.nikol.mod.app.AppMods
import io.github.mataku.nikol.session.TerminalSession
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.MINIMUM_PANE
import io.github.mataku.nikol.state.SplitNode
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.closeAsk
import io.github.mataku.nikol.state.workerTitle
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.AppName
import io.github.mataku.nikol.ui.CloseConfirmation
import io.github.mataku.nikol.ui.FindBar
import io.github.mataku.nikol.ui.FooterView
import io.github.mataku.nikol.ui.Glyphs
import io.github.mataku.nikol.ui.HeaderButton
import io.github.mataku.nikol.ui.LatencyProbe
import io.github.mataku.nikol.ui.LocalAgentIcons
import io.github.mataku.nikol.ui.LocalModAgentIcon
import io.github.mataku.nikol.ui.LocalModMenu
import io.github.mataku.nikol.ui.LocalModInput
import io.github.mataku.nikol.ui.ModInput
import io.github.mataku.nikol.ui.AgentIconView
import io.github.mataku.nikol.ui.LocalInterfaceText
import io.github.mataku.nikol.ui.LocalModTerminal
import io.github.mataku.nikol.ui.LocalModShowsMarkdown
import io.github.mataku.nikol.ui.LocalModWebView
import io.github.mataku.nikol.ui.LocalTitleBarRegions
import io.github.mataku.nikol.ui.ModPanelView
import io.github.mataku.nikol.ui.ModPopupView
import io.github.mataku.nikol.ui.NoticeStack
import io.github.mataku.nikol.ui.PANE_HEADER_HEIGHT
import io.github.mataku.nikol.ui.PaneHandles
import io.github.mataku.nikol.ui.PaneHeader
import io.github.mataku.nikol.chrome.PaneHeaderModel
import io.github.mataku.nikol.ui.PaneMinimum
import io.github.mataku.nikol.ui.PasteConfirmation
import io.github.mataku.nikol.ui.ShortcutList
import io.github.mataku.nikol.ui.SidebarView
import io.github.mataku.nikol.ui.LocalModTextField
import io.github.mataku.nikol.ui.ModTextFieldHost
import io.github.mataku.nikol.ui.Spacing
import io.github.mataku.nikol.ui.SplitView
import io.github.mataku.nikol.ui.TITLE_BAR_HEIGHT
import io.github.mataku.nikol.ui.TabBar
import io.github.mataku.nikol.ui.TerminalView
import io.github.mataku.nikol.ui.WindowAppearance
import io.github.mataku.nikol.ui.WorkerPopup
import io.github.mataku.nikol.ui.cells
import io.github.mataku.nikol.ui.closeQuestion
import io.github.mataku.nikol.ui.crossfadeOnChange
import io.github.mataku.nikol.ui.installTitleBar
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacContextMenuRepresentation
import io.github.mataku.nikol.ui.mac.MacWebView
import io.github.mataku.nikol.ui.opaque
import io.github.mataku.nikol.ui.rememberAgentIcons
import io.github.mataku.nikol.ui.rememberGlyphs
import io.github.mataku.nikol.ui.rememberInterfaceText
import io.github.mataku.nikol.ui.rememberPaneDrag
import io.github.mataku.nikol.ui.terminalInset
import io.github.mataku.nikol.ui.widthDp
import io.github.mataku.nikol.webview.WebViewOverlay
import io.github.mataku.nikol.webview.coverWebViews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

private const val SPLIT_BORDER_ALPHA = 0.12f
private val FIND_INSET = PaddingValues(Spacing.s)

private val FIND_OVER_WORKER = PaddingValues(top = Spacing.xl + Spacing.grid(10), end = Spacing.xl + Spacing.s)

/** The size the main window opens at. */
val DEFAULT_WINDOW_SIZE = DpSize(1050.dp + SIDEBAR_DEFAULT_WIDTH.dp, 720.dp)

/** Where the main window's terminals and agent icons come from, and what it tells its owner. */
class AppWindowHost(
  val terminals: (TerminalId) -> TerminalSession?,
  val agentIconFiles: suspend () -> Map<String, String>,
  val onFirstSize: (GridSize) -> Unit,
  val probe: LatencyProbe? = null,
  val alwaysOnTop: Boolean = false,
  val webViewOverlay: WebViewOverlay = WebViewOverlay.of(null),
  val onShown: (ComposeWindow) -> Unit = {},
  val windowSize: DpSize = DEFAULT_WINDOW_SIZE,
)

/** The main window: the parts that need the AWT window, around [AppContent]. */
@Composable
fun ApplicationScope.AppWindow(state: AppState, keys: KeyMap, popupMods: List<ListedMod>, mods: AppMods, host: AppWindowHost, run: (Command) -> Unit) {
  val theme = state.theme
  Window(
    onCloseRequest = { run(Command.Quit) },
    title = windowTitle(state),
    state = rememberWindowState(size = host.windowSize),
    alwaysOnTop = host.alwaysOnTop,
  ) {
    AppMenuBar()
    val installed = remember { installTitleBar(window) }
    val webViewsCovered = state.overlays.coverWebViews()
    // Kept while the cover does not change, so that a new lambda does not recompose the panels on every change of the state.
    val webView: @Composable (ModNode.WebView, Modifier) -> Unit = remember(window, webViewsCovered) {
      { node, modifier -> MacWebView(window, node.url, node.colorScheme, webViewsCovered, host.webViewOverlay, modifier) }
    }
    WindowAppearance(window, theme)
    // Read inside the window: Compose provides the system theme to each window's content and not to the application scope.
    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(systemDark) { run(Command.SystemAppearance(systemDark)) }
    var trafficLightsWidth by remember { mutableStateOf(0.dp) }
    LaunchedEffect(installed) {
      withFrameNanos {}
      trafficLightsWidth = installed.trafficLightsWidth()
    }
    var agentIconFiles by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(state.overlays.showingSettings) { agentIconFiles = withContext(Dispatchers.IO) { host.agentIconFiles() } }
    val agentIconSvgs = remember(agentIconFiles, theme.isDark) { agentIconSvgs(agentIconFiles, theme.isDark) }
    host.probe?.let { probe -> LaunchedEffect(Unit) { probe.run(window) { run(Command.Quit) } } }
    LaunchedEffect(window) { host.onShown(window) }
    DisposableEffect(window) {
      val focus = object : WindowAdapter() {
        override fun windowGainedFocus(e: WindowEvent) = run(Command.WindowFocus(true))

        override fun windowLostFocus(e: WindowEvent) = run(Command.WindowFocus(false))
      }
      window.addWindowFocusListener(focus)
      onDispose { window.removeWindowFocusListener(focus) }
    }
    CompositionLocalProvider(
      LocalTitleBarRegions provides installed.regions,
      LocalInterfaceText provides rememberInterfaceText(state.settings),
      LocalAgentIcons provides rememberAgentIcons(agentIconSvgs),
      LocalModAgentIcon provides MOD_AGENT_ICON,
    ) {
      AppContent(state, keys, popupMods, mods, host, run, AppChrome(installed.height, trafficLightsWidth, webView))
    }
    state.overlays.pendingPaste?.let { PasteConfirmation(it, run) }
    state.overlays.pendingClose?.let(state::closeAsk)?.let { CloseConfirmation(it.tab, closeQuestion(it), run) }
  }
}

// One value for the whole app rather than a lambda made in the composition, which would differ on each recomposition and redraw every mod view under it.
private val MOD_AGENT_ICON: @Composable (String, Modifier) -> Unit = { app, modifier -> AgentIconView(app, modifier) }

/** What the window around [AppContent] gives it: the height of the title bar it draws under, the width the traffic lights take, and how a web page is drawn. */
class AppChrome(val titleBar: Dp, val trafficLightsWidth: Dp, val webView: @Composable (ModNode.WebView, Modifier) -> Unit)

/** Everything inside the main window: the sidebar, the tabs and their panes, the mods, and what shows over them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppContent(state: AppState, keys: KeyMap, popupMods: List<ListedMod>, mods: AppMods, host: AppWindowHost, run: (Command) -> Unit, chrome: AppChrome) {
  val theme = state.theme
  val modPanel by mods.right.panel.collectAsState()
  val footerPanel by mods.footer.panel.collectAsState()
  val sidebarShown by mods.sidebar.present.collectAsState()
  val popupPanel by mods.popups.panel.collectAsState()
  val sideMods by mods.sides.views.collectAsState()
  val tabBar = remember(state) { state.tabBarModel() }
  val titleBar = chrome.titleBar
  var popupBounds by remember { mutableStateOf<Rect?>(null) }
  var popupButtons by remember { mutableStateOf(emptyMap<String, Rect>()) }
  val glyphs = rememberGlyphs(state.settings)
  val contextMenu = remember(theme) { MacContextMenuRepresentation(MacColors.from(theme)) }
  val density = LocalDensity.current
  val shownSide = sideMods.firstOrNull { it.id == state.sideMod }?.takeIf { it.panel?.isShown == true }
  val shownPanel = modPanel?.takeIf { it.isShown && !state.panelHidden }
  val paneDrag = rememberPaneDrag(paneWants(state, sidebarShown, shownSide, shownPanel), shownSide?.id, shownPanel != null)
  val shownSideId by rememberUpdatedState(shownSide?.id)
  CompositionLocalProvider(LocalContextMenuRepresentation provides contextMenu) {
    Box(Modifier.fillMaxSize().onSizeChanged { paneDrag.windowWidth.value = with(density) { it.width.toDp().value.toInt() } }.crossfadeOnChange(theme).closesPopupOnClickOutside(state.overlays.popupMod != null, { listOfNotNull(popupBounds) + popupButtons.values }) { run(Command.ClosePopup) }) {
      Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
        if (sidebarShown) AppSidebar(mods, theme, run, paneDrag.sidebarWidth, titleBar)
        Column(Modifier.weight(1f).fillMaxHeight()) {
          // Without the sidebar under them, the window's traffic lights sit over the tab bar's start.
          AppTabBar(tabBar, theme, run, start = if (sidebarShown) 0.dp else chrome.trafficLightsWidth, titleBar, headerButtons(popupMods, modPanel, sideMods, state)) { id, rect ->
            popupButtons = if (rect == null) popupButtons - id else popupButtons + (id to rect)
          }
          Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
              PaneArea(state, keys, host, run, glyphs, Modifier.fillMaxWidth().weight(1f))
              footerPanel?.let { panel -> CompositionLocalProvider(LocalModInput provides mods.footer.input) { FooterView(panel, theme, mods.footer::click) } }
            }
            sideMods.firstOrNull { it.id == state.sideMod }?.let { side -> SideMod(side, mods, theme, glyphs, keys, run, chrome.webView, paneDrag.sideWidth) }
          }
        }
        shownPanel?.let { panel ->
          CompositionLocalProvider(LocalModWebView provides chrome.webView, LocalModShowsMarkdown provides true, LocalModMenu provides mods.right::menu, LocalModInput provides mods.right.input) {
            ModPanelView(panel, theme, mods.right::click, Modifier.widthDp(paneDrag.panelWidth).fillMaxHeight(), topInset = titleBar)
          }
        }
      }
      PaneHandles(
        paneDrag,
        titleBar,
        sidebarShown = sidebarShown,
        sideShown = shownSide != null,
        panelShown = shownPanel != null,
        onSidebarWidth = { run(Command.SetSidebarWidth(it)) },
        onSideWidth = { width -> shownSideId?.let { run(Command.SetSideModWidth(it, width)) } },
        onPanelWidth = { run(Command.SetPanelModWidth(it)) },
      )
      if (sidebarShown) AppName(titleBar, chrome.trafficLightsWidth, theme)
      PopupAndShortcuts(state, popupPanel, mods, keys, run, titleBar) { popupBounds = it }
    }
  }
}

/** The widths the columns on screen ask for; a column not shown asks for none. */
private fun paneWants(state: AppState, sidebarShown: Boolean, side: SideModView?, panel: ModPanel?) = PaneWants(
  state.sidebarWidth.takeIf { sidebarShown },
  side?.let { state.sideModWidths[it.id] ?: it.width },
  panel?.let { state.panelModWidth ?: PANEL_MOD_DEFAULT_WIDTH },
)

/** The sidebar mod's column, with the menus and the text field the sidebar alone gets. */
// Takes the width as a function rather than a sized Modifier: widthDp makes a new Modifier on every call, which would redraw the sidebar on every change of the state.
@Composable
private fun AppSidebar(mods: AppMods, theme: Theme, run: (Command) -> Unit, width: () -> Int, titleBar: Dp) {
  val panel by mods.sidebar.panel.collectAsState()
  val field = remember(mods, run) { ModTextFieldHost(mods.sidebar::submit, mods.sidebar::cancel, focused = { run(Command.SetModFieldFocused(it)) }) }
  CompositionLocalProvider(LocalModMenu provides mods.sidebar::menu, LocalModTextField provides field, LocalModInput provides mods.sidebar.input) {
    SidebarView(panel, theme, mods.sidebar::click, Modifier.widthDp(width).fillMaxHeight(), topInset = titleBar)
  }
}

@Composable
private fun AppTabBar(
  model: TabBarModel?,
  theme: Theme,
  run: (Command) -> Unit,
  start: Dp,
  titleBar: Dp,
  buttons: List<HeaderButton>,
  onButtonBounds: (String, Rect?) -> Unit,
) {
  TabBar(
    model,
    theme,
    run,
    Modifier.fillMaxWidth()
      .background(Color(opaque(theme.chrome)))
      .padding(start = start)
      .height(if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT),
    buttons = buttons,
    onButtonBounds = onButtonBounds,
  )
}

/** The panes of the tab on screen, with the worker shown over its caller, the find bar and the notices; tells [AppWindowHost.onFirstSize] the grid it first has room for. */
@Composable
private fun PaneArea(state: AppState, keys: KeyMap, host: AppWindowHost, run: (Command) -> Unit, glyphs: Glyphs, modifier: Modifier) {
  val theme = state.theme
  val inset = terminalInset()
  val density = LocalDensity.current
  var started by remember { mutableStateOf(false) }
  val findBar = remember(state) { findBarModel(state) }
  Box(
    modifier.onSizeChanged {
      if (!started) {
        started = true
        host.onFirstSize(glyphs.cells(inset).gridFor(it.width, it.height - with(density) { PANE_HEADER_HEIGHT.roundToPx() }))
      }
    },
  ) {
    val workspace = state.currentWorkspace
    val worker = state.shownWorkerTab
    val takesFocus = terminalTakesFocus(state)
    val paneTakesFocus = takesFocus && worker == null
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
      ) { tab, terminal, header, focusedPane, paneModifier ->
        Pane(PaneShown(tab, terminal, header, focusedPane, split), host, glyphs, theme, keys, run, paneModifier, paneTakesFocus) {
          if (focusedPane) {
            val workerSession = worker?.terminal?.let(host.terminals)
            if (workerTitle != null && workerSession != null) {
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
    NoticeStack(state.notices, state.modNotices, state.windowFocused, theme, run, Modifier.align(Alignment.BottomEnd).padding(Spacing.m))
  }
}

/** Which pane [Pane] draws, and how it stands among the tab's panes. */
private class PaneShown(val tab: TabId, val terminal: TerminalId, val header: PaneHeaderModel, val focused: Boolean, val split: Boolean)

/** One pane: its header and its terminal, with [over] drawn on top of the terminal. */
@Composable
private fun Pane(pane: PaneShown, host: AppWindowHost, glyphs: Glyphs, theme: Theme, keys: KeyMap, run: (Command) -> Unit, modifier: Modifier, takesFocus: Boolean, over: @Composable BoxScope.() -> Unit) {
  val dimmed = pane.split && !pane.focused
  Column(modifier) {
    PaneHeader(pane.header, theme, dimmed = dimmed, onFocus = { run(Command.SelectTab(pane.tab)) }, onClose = { run(Command.CloseTab(pane.tab)) }, prism = pane.split && pane.focused)
    Box(Modifier.fillMaxWidth().weight(1f)) {
      host.terminals(pane.terminal)?.let { session ->
        key(pane.terminal) {
          TerminalView(
            session, glyphs, theme, if (pane.focused) host.probe else null, run, Modifier.fillMaxSize(),
            takesFocus = takesFocus && pane.focused,
            keyMap = keys,
            focusedPane = pane.focused,
            dimmed = dimmed,
            onFocusPane = { run(Command.SelectTab(pane.tab)) },
          )
        }
      }
      over()
    }
  }
}

/** The popup mod that is open and the shortcut list, over everything else in the window. */
@Composable
private fun PopupAndShortcuts(state: AppState, popupPanel: ModPanel?, mods: AppMods, keys: KeyMap, run: (Command) -> Unit, titleBar: Dp, onPopupBounds: (Rect?) -> Unit) {
  state.overlays.popupMod?.let { id ->
    CompositionLocalProvider(LocalModInput provides mods.popups.input) {
      ModPopupView(id, popupPanel?.takeIf { it.id == id }, state.theme, keys, run, mods.popups::click, mods.popups::key, mods.popups::change, onPopupBounds, titleBar)
    }
  }
  if (state.overlays.showingShortcuts) ShortcutList(keys, state.theme, run)
}

/** A side mod beside the terminal, with the terminals and web pages it shows. */
@Composable
private fun SideMod(side: SideModView, mods: AppMods, theme: Theme, glyphs: Glyphs, keys: KeyMap, run: (Command) -> Unit, webView: @Composable (ModNode.WebView, Modifier) -> Unit, width: () -> Int) {
  val panel = side.panel?.takeIf { it.isShown } ?: return
  val terminal: @Composable (String, Modifier) -> Unit = { id, modifier ->
    mods.terminals.session(side.id, id)?.let { session ->
      key(session) { TerminalView(session, glyphs, theme, null, run, modifier, takesFocus = false, keyMap = keys) }
    }
  }
  // Keyed by the mod, so that the next side mod shown never takes over the page of the one before.
  key(side.id) {
    val menu: (String, String) -> Unit = remember(side.id) { { button, item -> mods.sides.menu(side.id, button, item) } }
    val input = remember(side.id) { ModInput({ part, item -> mods.sides.select(side.id, part, item) }, { slider, value -> mods.sides.slide(side.id, slider, value) }) }
    CompositionLocalProvider(
      LocalModTerminal provides terminal,
      LocalModWebView provides webView,
      LocalModShowsMarkdown provides true,
      LocalModMenu provides menu,
      LocalModInput provides input,
    ) {
      ModPanelView(panel, theme, { id -> mods.sides.click(side.id, id) }, Modifier.widthDp(width).fillMaxHeight(), onClose = { run(Command.ToggleSide(side.id)) })
    }
  }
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
