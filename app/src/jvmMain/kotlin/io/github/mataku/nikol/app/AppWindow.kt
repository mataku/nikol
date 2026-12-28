package io.github.mataku.nikol.app

import io.github.mataku.nikol.app.scheduler.SCHEDULER_SIDE
import io.github.mataku.nikol.app.scheduler.TASK_FILE_NAME
import io.github.mataku.nikol.app.scheduler.needsYou
import io.github.mataku.nikol.app.scheduler.schedulerModel
import io.github.mataku.nikol.app.scheduler.scheduledLine
import io.github.mataku.nikol.app.scheduler.systemCalendar
import io.github.mataku.nikol.app.settings.defaultConfigDirectory
import io.github.mataku.nikol.app.ui.SchedulerPane
import io.github.mataku.nikol.ui.core.mac.AppMenuBar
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
import io.github.mataku.nikol.app.chrome.PANEL_LENS_DEFAULT_WIDTH
import io.github.mataku.nikol.app.chrome.PaneAreaModel
import io.github.mataku.nikol.app.chrome.PaneWants
import io.github.mataku.nikol.app.chrome.paneAreaModel
import io.github.mataku.nikol.app.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.app.chrome.agentIconSvgs
import io.github.mataku.nikol.app.chrome.TabBarModel
import io.github.mataku.nikol.app.chrome.tabBarModel
import io.github.mataku.nikol.app.chrome.windowTitle
import io.github.mataku.nikol.app.input.KeyMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.lens.runtime.ActionQuestion
import io.github.mataku.nikol.lens.runtime.ListedLens
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.SideLensView
import io.github.mataku.nikol.app.lens.AppLenses
import io.github.mataku.nikol.app.persist.SavedWindow
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.app.state.Overlays
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.MINIMUM_PANE
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.closeAsk
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.ui.AppName
import io.github.mataku.nikol.app.ui.CloseConfirmation
import io.github.mataku.nikol.app.ui.FindBar
import io.github.mataku.nikol.app.ui.FooterView
import io.github.mataku.nikol.app.ui.HeaderBar
import io.github.mataku.nikol.app.lens.HeaderKind
import io.github.mataku.nikol.app.lens.headerTargets
import io.github.mataku.nikol.app.lens.SCHEDULER_HEADER_ID
import io.github.mataku.nikol.app.lens.shownHeaderButtons
import io.github.mataku.nikol.app.ui.Glyphs
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.app.ui.HeaderButton
import io.github.mataku.nikol.app.ui.LatencyProbe
import io.github.mataku.nikol.app.ui.LocalAgentIcons
import io.github.mataku.nikol.lens.runtime.ui.LocalLensAgentIcon
import io.github.mataku.nikol.lens.runtime.ui.LocalLensMenu
import io.github.mataku.nikol.lens.runtime.ui.LocalLensInput
import io.github.mataku.nikol.lens.runtime.ui.LensInput
import io.github.mataku.nikol.app.ui.AgentIconView
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTerminal
import io.github.mataku.nikol.lens.runtime.ui.LocalLensShowsDocuments
import io.github.mataku.nikol.lens.runtime.ui.LocalLensWebView
import io.github.mataku.nikol.ui.core.LocalTitleBarRegions
import io.github.mataku.nikol.lens.runtime.ui.LensPanelView
import io.github.mataku.nikol.app.ui.LensPopupView
import io.github.mataku.nikol.app.ui.NoticeStack
import io.github.mataku.nikol.app.ui.PANE_HEADER_HEIGHT
import io.github.mataku.nikol.app.ui.PaneHandles
import io.github.mataku.nikol.app.ui.PaneHeader
import io.github.mataku.nikol.app.chrome.PaneHeaderModel
import io.github.mataku.nikol.app.ui.PaneMinimum
import io.github.mataku.nikol.app.ui.PasteConfirmation
import io.github.mataku.nikol.app.ui.ShortcutList
import io.github.mataku.nikol.app.ui.SidebarView
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTextField
import io.github.mataku.nikol.lens.runtime.ui.LensTextFieldHost
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.app.ui.SplitView
import io.github.mataku.nikol.app.ui.TITLE_BAR_HEIGHT
import io.github.mataku.nikol.app.ui.TabBar
import io.github.mataku.nikol.app.ui.TerminalView
import io.github.mataku.nikol.app.ui.WindowAppearance
import io.github.mataku.nikol.app.ui.WorkerPopup
import io.github.mataku.nikol.app.ui.cells
import io.github.mataku.nikol.app.ui.closeQuestion
import io.github.mataku.nikol.ui.core.crossfadeOnChange
import io.github.mataku.nikol.app.ui.installTitleBar
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacContextMenuRepresentation
import io.github.mataku.nikol.app.ui.mac.MacWebView
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.app.ui.rememberAgentIcons
import io.github.mataku.nikol.app.ui.rememberGlyphs
import io.github.mataku.nikol.ui.core.rememberInterfaceText
import io.github.mataku.nikol.app.ui.rememberPaneDrag
import io.github.mataku.nikol.app.ui.terminalInset
import io.github.mataku.nikol.app.ui.widthDp
import io.github.mataku.nikol.app.webview.WebViewOverlay
import io.github.mataku.nikol.app.webview.coverWebViews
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
  val shownFolder: () -> String? = { null },
  val probe: LatencyProbe? = null,
  val alwaysOnTop: Boolean = false,
  val webViewOverlay: WebViewOverlay = WebViewOverlay.of(null),
  val onShown: (ComposeWindow) -> Unit = {},
  val windowSize: DpSize = DEFAULT_WINDOW_SIZE,
  val savedWindow: SavedWindow? = null,
  val onWindowMoved: (SavedWindow) -> Unit = {},
)

/** The main window: the parts that need the AWT window, around [AppContent]. */
// Takes the whole state as the window's root: it builds the models the composables under it take, which is where AppState stops.
@Suppress("ComposableParameterType")
@Composable
fun ApplicationScope.AppWindow(state: AppState, keys: KeyMap, popupLenses: List<ListedLens>, lenses: AppLenses, host: AppWindowHost, frontRequests: Int, run: (Command) -> Unit) {
  val theme = state.theme
  val windowState = rememberRestoredWindowState(host.savedWindow, host.windowSize)
  ReportWindowPlace(windowState, host.onWindowMoved)
  Window(
    onCloseRequest = { run(Command.Quit) },
    title = windowTitle(state),
    state = windowState,
    alwaysOnTop = host.alwaysOnTop,
  ) {
    AppMenuBar()
    // Not for the first value, which would take the focus from another app at launch.
    LaunchedEffect(frontRequests) { if (frontRequests > 0) window.toFront() }
    val installed = remember { installTitleBar(window) }
    val webViewsCovered = state.overlays.coverWebViews()
    // Kept while the cover does not change, so that a new lambda does not recompose the panels on every change of the state.
    val webView: @Composable (LensNode.WebView, Modifier) -> Unit = remember(window, webViewsCovered) {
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
      LocalLensAgentIcon provides LENS_AGENT_ICON,
    ) {
      AppContent(state, keys, popupLenses, lenses, host, run, AppChrome(installed.height, trafficLightsWidth, webView))
    }
    state.overlays.pendingPaste?.let { PasteConfirmation(it, run) }
    state.overlays.pendingClose?.let(state::closeAsk)?.let { CloseConfirmation(it.tab, closeQuestion(it), run) }
  }
}

// One value for the whole app rather than a lambda made in the composition, which would differ on each recomposition and redraw every lens view under it.
private val LENS_AGENT_ICON: @Composable (String, Modifier) -> Unit = { app, modifier -> AgentIconView(app, modifier) }

/** What the window around [AppContent] gives it: the height of the title bar it draws under, the width the traffic lights take, and how a web page is drawn. */
class AppChrome(val titleBar: Dp, val trafficLightsWidth: Dp, val webView: @Composable (LensNode.WebView, Modifier) -> Unit)

/** Everything inside the main window: the sidebar, the tabs and their panes, the lenses, and what shows over them. */
// Takes the whole state for the same reason as AppWindow: the models of the sidebar, the tab bar and the panes are built here.
@Suppress("ComposableParameterType")
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppContent(state: AppState, keys: KeyMap, popupLenses: List<ListedLens>, lenses: AppLenses, host: AppWindowHost, run: (Command) -> Unit, chrome: AppChrome) {
  val theme = state.theme
  val lensPanel by lenses.right.panel.collectAsState()
  val footerPanel by lenses.footer.panel.collectAsState()
  val headerPanel by lenses.header.panel.collectAsState()
  val sidebarShown by lenses.sidebar.present.collectAsState()
  val popupPanel by lenses.popups.panel.collectAsState()
  val sideLenses by lenses.sides.views.collectAsState()
  val tabBar = remember(state) { state.tabBarModel() }
  val paneArea = remember(state) { state.paneAreaModel() }
  val titleBar = chrome.titleBar
  var popupBounds by remember { mutableStateOf<Rect?>(null) }
  var popupButtons by remember { mutableStateOf(emptyMap<String, Rect>()) }
  val glyphs = rememberGlyphs(state.settings)
  val contextMenu = remember(theme) { MacContextMenuRepresentation(MacColors.from(theme)) }
  val density = LocalDensity.current
  val shownSide = shownSideOf(state, sideLenses)
  val sideId = shownSide?.first
  val shownPanel = lensPanel?.takeIf { it.isShown && !state.panelHidden }
  val paneDrag = rememberPaneDrag(paneWants(state, sidebarShown, shownSide?.second, shownPanel), sideId, shownPanel != null)
  val shownSideId by rememberUpdatedState(sideId)
  CompositionLocalProvider(LocalContextMenuRepresentation provides contextMenu) {
    Box(Modifier.fillMaxSize().onSizeChanged { paneDrag.windowWidth.value = with(density) { it.width.toDp().value.toInt() } }.crossfadeOnChange(theme).closesPopupOnClickOutside(state.overlays.showingPopupFrame, { listOfNotNull(popupBounds) + popupButtons.values }) { run(Command.ClosePopupByPress) }) {
      Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
        if (sidebarShown) AppSidebar(lenses, theme, run, paneDrag.sidebarWidth, titleBar)
        Column(Modifier.weight(1f).fillMaxHeight()) {
          // Without the sidebar under them, the window's traffic lights sit over the tab bar's start.
          val headerBar = HeaderBar(headerPanel?.tree, headerButtons(popupLenses, lensPanel, sideLenses, state))
          // A side whose button the header lens leaves out gets a × instead, or nothing would close it.
          val shownButtons = remember(headerBar) { shownHeaderButtons(headerBar.tree, headerBar.buttons.mapValues { it.value.button }) }
          AppTabBar(tabBar, theme, run, start = if (sidebarShown) 0.dp else chrome.trafficLightsWidth, titleBar, headerBar, lenses.header::click) { id, rect ->
            popupButtons = if (rect == null) popupButtons - id else popupButtons + (id to rect)
          }
          Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
              PaneArea(paneArea, theme, keys, host, run, glyphs, Modifier.fillMaxWidth().weight(1f))
              footerPanel?.let { panel -> CompositionLocalProvider(LocalLensInput provides lenses.footer.inputWithoutReorder) { FooterView(panel, theme, lenses.footer::click) } }
            }
            if (state.sideLens == SCHEDULER_SIDE) Scheduler(state, theme, run, host.shownFolder, paneDrag.sideWidth, closable = SCHEDULER_HEADER_ID !in shownButtons)
            sideLenses.firstOrNull { it.id == state.sideLens }?.let { side -> SideLens(side, lenses, theme, glyphs, keys, run, chrome.webView, paneDrag.sideWidth, closable = side.closeButton || side.id !in shownButtons) }
          }
        }
        shownPanel?.let { panel ->
          CompositionLocalProvider(LocalLensWebView provides chrome.webView, LocalLensShowsDocuments provides true, LocalLensMenu provides lenses.right::menu, LocalLensInput provides lenses.right.input) {
            LensPanelView(panel, theme, lenses.right::click, Modifier.widthDp(paneDrag.panelWidth).fillMaxHeight(), topInset = titleBar)
          }
        }
      }
      PaneHandles(
        paneDrag,
        titleBar,
        sidebarShown = sidebarShown,
        sideShown = sideId != null,
        panelShown = shownPanel != null,
        onSidebarWidth = { run(Command.SetSidebarWidth(it)) },
        onSideWidth = { width -> shownSideId?.let { run(Command.SetSideLensWidth(it, width)) } },
        onPanelWidth = { run(Command.SetPanelLensWidth(it)) },
      )
      if (sidebarShown) AppName(titleBar, chrome.trafficLightsWidth, theme)
      PopupAndShortcuts(state.overlays, theme, popupPanel, lenses, keys, run, titleBar) { popupBounds = it }
    }
  }
}

/** The side shown beside the terminal, the scheduler's pane or a side lens, with the width it asks for. */
private fun shownSideOf(state: AppState, sides: List<SideLensView>): Pair<String, Int>? {
  if (state.sideLens == SCHEDULER_SIDE) return SCHEDULER_SIDE to (state.sideLensWidths[SCHEDULER_SIDE] ?: SCHEDULER_WIDTH)
  val side = sides.firstOrNull { it.id == state.sideLens }?.takeIf { it.panel?.isShown == true } ?: return null
  return side.id to (state.sideLensWidths[side.id] ?: side.width)
}

/** The widths the columns on screen ask for; a column not shown asks for none. */
private fun paneWants(state: AppState, sidebarShown: Boolean, sideWidth: Int?, panel: LensPanel?) = PaneWants(
  state.sidebarWidth.takeIf { sidebarShown },
  sideWidth,
  panel?.let { state.panelLensWidth ?: PANEL_LENS_DEFAULT_WIDTH },
)

/** The sidebar lens's column, with the menus and the text field the sidebar alone gets. */
@Composable
private fun AppSidebar(lenses: AppLenses, theme: Theme, run: (Command) -> Unit, width: () -> Int, titleBar: Dp) {
  val panel by lenses.sidebar.panel.collectAsState()
  val field = remember(lenses, run) { LensTextFieldHost(lenses.sidebar::submit, lenses.sidebar::cancel, focused = { field, focused -> run(Command.SetLensFieldFocused(field, focused)) }) }
  CompositionLocalProvider(LocalLensMenu provides lenses.sidebar::menu, LocalLensTextField provides field, LocalLensInput provides lenses.sidebar.input) {
    SidebarView(panel, theme, lenses.sidebar::click, Modifier.widthDp(width).fillMaxHeight(), topInset = titleBar)
  }
}

@Composable
private fun AppTabBar(
  model: TabBarModel?,
  theme: Theme,
  run: (Command) -> Unit,
  start: Dp,
  titleBar: Dp,
  header: HeaderBar,
  onHeaderClick: (String) -> Unit,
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
    header = header,
    onHeaderClick = onHeaderClick,
    onButtonBounds = onButtonBounds,
  )
}

/** The panes of the tab on screen, with the worker shown over its caller, the find bar and the notices; tells [AppWindowHost.onFirstSize] the grid it first has room for. */
@Composable
private fun PaneArea(model: PaneAreaModel, theme: Theme, keys: KeyMap, host: AppWindowHost, run: (Command) -> Unit, glyphs: Glyphs, modifier: Modifier) {
  val inset = terminalInset()
  val density = LocalDensity.current
  var started by remember { mutableStateOf(false) }
  Box(
    modifier.onSizeChanged {
      if (!started) {
        started = true
        host.onFirstSize(glyphs.cells(inset).gridFor(it.width, it.height - with(density) { PANE_HEADER_HEIGHT.roundToPx() }))
      }
    },
  ) {
    val worker = model.worker
    val takesFocus = model.takesFocus
    val paneTakesFocus = takesFocus && worker == null
    val splitModel = model.split
    val findBar = model.findBar
    val findTerminal = model.findTerminal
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
            if (worker != null && workerSession != null) {
              // The lambda captures the terminal alone: the worker's model is made anew with each pane area model, and would make the lambda anew with it.
              val workerTerminal = worker.terminal
              WorkerPopup(worker.title, theme, run) { popup ->
                key(workerTerminal) {
                  TerminalView(
                    workerSession, glyphs, theme, null, run, popup,
                    takesFocus = takesFocus,
                    keyMap = keys,
                    onDropFiles = { run(Command.DropFiles(workerTerminal, it)) },
                    onTyped = { run(Command.TerminalTyped(workerTerminal)) },
                  )
                }
              }
            }
            findBar?.let { bar ->
              key(findTerminal) {
                FindBar(bar, theme, keys, run, Modifier.align(Alignment.TopEnd).padding(if (bar.overWorker) FIND_OVER_WORKER else FIND_INSET))
              }
            }
          }
        }
      }
    }
    NoticeStack(model.notices, model.lensNotices, theme, run, Modifier.align(Alignment.BottomEnd).padding(Spacing.m))
  }
}

/** Which pane [Pane] draws, and how it stands among the tab's panes. A data class, so that an unchanged pane compares equal and Compose skips it. */
private data class PaneShown(val tab: TabId, val terminal: TerminalId, val header: PaneHeaderModel, val focused: Boolean, val split: Boolean)

/** One pane: its header and its terminal, with [over] drawn on top of the terminal. */
@Composable
private fun Pane(pane: PaneShown, host: AppWindowHost, glyphs: Glyphs, theme: Theme, keys: KeyMap, run: (Command) -> Unit, modifier: Modifier, takesFocus: Boolean, over: @Composable BoxScope.() -> Unit) {
  val dimmed = pane.split && !pane.focused
  // The lambdas capture the tab and its terminal alone, so that they stay the same while the rest of the pane changes.
  val tab = pane.tab
  val terminal = pane.terminal
  Column(modifier) {
    PaneHeader(pane.header, theme, dimmed = dimmed, onFocus = { run(Command.SelectTab(tab)) }, onClose = { run(Command.CloseTab(tab)) }, prism = pane.split && pane.focused)
    Box(Modifier.fillMaxWidth().weight(1f)) {
      host.terminals(pane.terminal)?.let { session ->
        key(pane.terminal) {
          TerminalView(
            session, glyphs, theme, if (pane.focused) host.probe else null, run, Modifier.fillMaxSize(),
            takesFocus = takesFocus && pane.focused,
            keyMap = keys,
            focusedPane = pane.focused,
            dimmed = dimmed,
            onFocusPane = { run(Command.SelectTab(tab)) },
            onDropFiles = { paths ->
              run(Command.SelectTab(tab))
              run(Command.DropFiles(terminal, paths))
            },
            onTyped = { run(Command.TerminalTyped(terminal)) },
          )
        }
      }
      over()
    }
  }
}

/** The popup lens that is open and the shortcut list, over everything else in the window. */
@Composable
private fun PopupAndShortcuts(
  overlays: Overlays,
  theme: Theme,
  popupPanel: LensPanel?,
  lenses: AppLenses,
  keys: KeyMap,
  run: (Command) -> Unit,
  titleBar: Dp,
  onPopupBounds: (Rect?) -> Unit,
) {
  overlays.popupLens?.let { id ->
    CompositionLocalProvider(LocalLensInput provides lenses.popups.inputWithoutReorder) {
      LensPopupView(id, popupPanel?.takeIf { it.id == id }, theme, keys, run, lenses.popups::click, lenses.popups::key, lenses.popups::change, onPopupBounds, titleBar)
    }
  }
  overlays.actionQuestion?.let { asked -> ActionQuestionView(asked, theme, lenses, keys, run, titleBar, onPopupBounds) }
  if (overlays.showingShortcuts) ShortcutList(keys, theme, titleBar, run)
}

/** The question an action asks, in the frame of a popup lens: its keys, clicks and typing go to the action, and closing it answers with nothing. */
@Composable
private fun ActionQuestionView(asked: Int, theme: Theme, lenses: AppLenses, keys: KeyMap, run: (Command) -> Unit, titleBar: Dp, onBounds: (Rect?) -> Unit) {
  // Read here rather than in the window's content: the question's tree changes with every letter typed, and only this view draws it.
  val shown by lenses.actions.question.collectAsState()
  val question: ActionQuestion = shown?.takeIf { it.number == asked } ?: return
  val id = "action/${question.number}"
  val number = question.number
  // No LocalLensInput: a question holds a field and rows, which answer through the three calls below.
  LensPopupView(
    id,
    LensPanel(question.name, question.tree, null, id),
    theme,
    keys,
    run,
    { button -> lenses.actions.input(number, "click", JsonObject(mapOf("id" to JsonPrimitive(button)))) },
    { key -> lenses.actions.input(number, "key", key) },
    { field, text -> lenses.actions.input(number, "change", JsonObject(mapOf("id" to JsonPrimitive(field), "text" to JsonPrimitive(text)))) },
    onBounds,
    titleBar,
  )
}

/** A side lens beside the terminal, with the terminals and web pages it shows. */
@Composable
private fun SideLens(
  side: SideLensView,
  lenses: AppLenses,
  theme: Theme,
  glyphs: Glyphs,
  keys: KeyMap,
  run: (Command) -> Unit,
  webView: @Composable (LensNode.WebView, Modifier) -> Unit,
  width: () -> Int,
  closable: Boolean,
) {
  val panel = side.panel?.takeIf { it.isShown } ?: return
  // The callbacks are made from the lens's id alone: one that captured the whole view, which holds the lens's tree, would be new with every render,
  // and every container and button of the panel would be drawn again rather than only the part that changed.
  val id = side.id
  val terminal: @Composable (String, Modifier) -> Unit = remember(id, lenses, glyphs, theme, run, keys) {
    { terminalId, modifier ->
      lenses.terminals.session(id, terminalId)?.let { session ->
        key(session) { TerminalView(session, glyphs, theme, null, run, modifier, takesFocus = false, keyMap = keys) }
      }
    }
  }
  val onClick: (String) -> Unit = remember(id, lenses) { { part -> lenses.sides.click(id, part) } }
  val onClose: (() -> Unit)? = remember(id, closable, run) { if (closable) ({ run(Command.ToggleSide(id)) }) else null }
  // Keyed by the lens, so that the next side lens shown never takes over the page of the one before.
  key(side.id) {
    val menu: (String, String) -> Unit = remember(side.id) { { button, item -> lenses.sides.menu(side.id, button, item) } }
    val input = remember(side.id) {
      LensInput(
        { part, item -> lenses.sides.select(side.id, part, item) },
        { slider, value -> lenses.sides.slide(side.id, slider, value) },
        { column, before -> lenses.sides.reorder(side.id, column, before) },
      )
    }
    CompositionLocalProvider(
      LocalLensTerminal provides terminal,
      LocalLensWebView provides webView,
      LocalLensShowsDocuments provides true,
      LocalLensMenu provides menu,
      LocalLensInput provides input,
    ) {
      LensPanelView(panel, theme, onClick, Modifier.widthDp(width).fillMaxHeight(), onClose = onClose)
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

/** Every button the header lens may place, by the id its `ui.headerButton` names it with. */
private fun headerButtons(popups: List<ListedLens>, panel: LensPanel?, sides: List<SideLensView>, state: AppState): Map<String, HeaderButton> {
  val panelLens = panel?.takeIf { it.id.isNotEmpty() }?.let { ListedLens(it.id, it.name, it.button) }
  val badges = sides.associate { it.id to it.badge }
  return headerTargets(popups, panelLens, sides.map { ListedLens(it.id, it.name, it.button) }).associate { target ->
    target.id to when (target.kind) {
      HeaderKind.POPUP -> HeaderButton(target.id, target.button, state.overlays.popupLens == target.id, Command.TogglePopup(target.id), isPopup = true)
      HeaderKind.PANEL -> HeaderButton(target.id, target.button, !state.panelHidden && panel?.isShown == true, Command.TogglePanel, isPopup = false)
      HeaderKind.SIDE -> HeaderButton(target.id, target.button, state.sideLens == target.id, Command.ToggleSide(target.id), isPopup = false, badge = badges[target.id] == true)
      HeaderKind.SCHEDULER -> HeaderButton(target.id, target.button, state.sideLens == SCHEDULER_SIDE, Command.ToggleScheduler, isPopup = false, badge = state.scheduler.needsYou(state))
    }
  }
}

private const val SCHEDULER_WIDTH = 440

/** The scheduler's side pane, with its model built here from the state. */
// Takes the whole state, as AppContent does, since the model is built here.
@Suppress("ComposableParameterType")
@Composable
private fun Scheduler(state: AppState, theme: Theme, run: (Command) -> Unit, shownFolder: () -> String?, width: () -> Int, closable: Boolean) {
  val home = remember { System.getProperty("user.home") }
  val model = remember(state.scheduler, state.terminals, state.workspaces) { state.schedulerModel(shortPath(TASK_PATH, home), System.currentTimeMillis(), systemCalendar) }
  val folder = remember(shownFolder) { { shownFolder()?.let { shortPath(it, home) }.orEmpty() } }
  val file = state.scheduler.file
  val settings = state.settings
  // Remembered: a bound reference made anew is a new value, which would redraw the pane on every change of the state.
  val problemOf = remember(file) { file::problemOf }
  val commandLine = remember(settings) { settings::scheduledLine }
  val close = remember(run) { { run(Command.ToggleScheduler) } }
  SchedulerPane(model, theme, run, problemOf, commandLine, folder, Modifier.widthDp(width).fillMaxHeight(), onClose = if (closable) close else null)
}

private val TASK_PATH: String = defaultConfigDirectory().resolve(TASK_FILE_NAME).toString()

private fun shortPath(path: String, home: String): String = if (path == home || path.startsWith("$home/")) "~" + path.removePrefix(home) else path
