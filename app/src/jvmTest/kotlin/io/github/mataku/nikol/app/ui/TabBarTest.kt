package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.chrome.tabBarModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.state.Floating
import io.github.mataku.nikol.app.state.NewTab
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.orchestratorSummary
import io.github.mataku.nikol.app.state.withOverlays
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.LocalTitleBarRegions
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.ui.core.view.TitleBarRegions
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.AfterTest
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.RowAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
class TabBarTest {
  private val commands = ArrayList<Command>()
  private val regions = TitleBarRegions()
  private var state by mutableStateOf(tabs(2))
  private var header by mutableStateOf<HeaderBar?>(null)
  private val headerClicks = ArrayList<String>()
  private val scene = ImageComposeScene(600, 40, Density(1f)) {
    CompositionLocalProvider(LocalTitleBarRegions provides regions) {
      TabBar(state.tabBarModel(), Theme.DEFAULT, { commands += it }, Modifier.fillMaxSize(), header = header, onHeaderClick = { headerClicks += it })
    }
  }
  private var time = 0L

  // Short names keep every tab at the 80 px minimum.
  private val firstTab = Offset(30f, 24f)
  private val secondTab = Offset(110f, 24f)
  private val firstClose = Offset(62f, 24f)
  private val newTab = Offset(176f, 24f)
  private val empty = Offset(400f, 20f)

  private fun tabs(count: Int) = AppState(
    terminals = (1..count).associate { TerminalId(it) to TerminalInfo(process = "z$it") },
    workspaces = listOf(Workspace(WorkspaceId(1), (1..count).map { Tab(TabId(it), TerminalId(it)) }, TabId(1))),
    activeWorkspace = WorkspaceId(1),
  )

  private fun render() {
    time += 16_000_000
    scene.render(time)
  }

  private fun click(at: Offset, button: PointerButton = PointerButton.Primary) {
    val pressed = if (button == PointerButton.Primary) PointerButtons(isPrimaryPressed = true) else PointerButtons(isSecondaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Move, at)
    scene.sendPointerEvent(PointerEventType.Press, at, buttons = pressed, button = button)
    scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
    render()
  }

  @AfterTest
  fun close() = scene.close()

  private fun drag(from: Offset, to: Offset, button: PointerButton = PointerButton.Primary) {
    val pressed = if (button == PointerButton.Primary) PointerButtons(isPrimaryPressed = true) else PointerButtons(isSecondaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Move, from)
    scene.sendPointerEvent(PointerEventType.Press, from, buttons = pressed, button = button)
    render()
    scene.sendPointerEvent(PointerEventType.Move, Offset((from.x + to.x) / 2, to.y), buttons = pressed)
    render()
    scene.sendPointerEvent(PointerEventType.Move, to, buttons = pressed)
    render()
    scene.sendPointerEvent(PointerEventType.Release, to, buttons = PointerButtons(), button = button)
    render()
  }

  @Test
  fun aTabDraggedPastTheNextOneShowsAndMovesAfterIt() {
    state = tabs(3)
    render()
    drag(firstTab, Offset(140f, 24f))
    assertEquals(listOf(Command.SelectTab(TabId(1)), Command.MoveTab(TabId(1), TabId(3))), commands)
  }

  @Test
  fun aTabDraggedPastTheLastOneMovesToTheEnd() {
    render()
    drag(firstTab, Offset(300f, 24f))
    assertEquals(Command.MoveTab(TabId(1), null), commands.last())
  }

  @Test
  fun aTabDraggedLeftMovesBeforeTheTabItPassed() {
    render()
    drag(secondTab, Offset(20f, 24f))
    assertEquals(Command.MoveTab(TabId(2), TabId(1)), commands.last())
  }

  @Test
  fun aTabDraggedBackToItsPlaceMovesNothingButIsShown() {
    render()
    drag(secondTab, Offset(130f, 24f))
    assertEquals(listOf<Command>(Command.SelectTab(TabId(2))), commands)
  }

  @Test
  fun aSlightMoveWhilePressingIsStillAClick() {
    render()
    drag(secondTab, Offset(secondTab.x + 2, secondTab.y))
    assertEquals(listOf<Command>(Command.SelectTab(TabId(2))), commands)
  }

  @Test
  fun aDragWithTheSecondaryButtonMovesNothing() {
    render()
    drag(firstTab, Offset(300f, 24f), PointerButton.Secondary)
    assertTrue(commands.none { it is Command.MoveTab })
  }

  @Test
  fun aNewTabAsksForNoFramesOnceDrawn() {
    render()
    state = tabs(3)
    render()
    render()
    assertFalse(scene.hasInvalidations())
  }

  @Test
  fun aClickOnATabShowsIt() {
    render()
    click(secondTab)
    assertEquals(listOf<Command>(Command.SelectTab(TabId(2))), commands)
  }

  @Test
  fun theCrossOnTheActiveTabClosesIt() {
    render()
    click(firstClose)
    assertEquals(listOf<Command>(Command.CloseTabGroup(TabId(1))), commands)
  }

  @Test
  fun thePlusOpensTheNewTabMenu() {
    render()
    click(newTab)
    assertEquals(listOf<Command>(Command.OpenNewTabMenu), commands)
  }

  @Test
  fun anItemOfTheOpenMenuOpensATabForIt() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalTitleBarRegions provides regions) {
        TabBar(tabs(2).withOverlays { it.copy(floating = Floating.NewTabMenu(orchestratorSummary(null))) }.tabBarModel(), Theme.DEFAULT, { commands += it }, Modifier.fillMaxWidth().height(40.dp))
      }
    }
    onNodeWithTag("new-tab-item-codex").performClick()
    assertEquals(listOf<Command>(Command.CreateTab(NewTab.Agent(AgentApp.CODEX))), commands)
  }

  @Test
  fun aRightClickDoesNotSelect() {
    render()
    click(secondTab, PointerButton.Secondary)
    assertTrue(commands.isEmpty())
  }

  @Test
  fun tabsAndThePlusTakeClicksAndTheRestDragsTheWindow() {
    render()
    assertTrue(regions.isClientArea(firstTab.x, firstTab.y))
    assertTrue(regions.isClientArea(secondTab.x, secondTab.y))
    assertTrue(regions.isClientArea(newTab.x, newTab.y))
    assertFalse(regions.isClientArea(empty.x, empty.y))
  }

  @Test
  fun closingTheFirstTabKeepsTheOthersClickable() {
    state = tabs(3)
    render()
    state = state.copy(workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(2), TerminalId(2)), Tab(TabId(3), TerminalId(3))), TabId(2))))
    render()
    assertTrue(regions.isClientArea(firstTab.x, firstTab.y))
    assertTrue(regions.isClientArea(secondTab.x, secondTab.y))
    click(secondTab)
    assertEquals(listOf<Command>(Command.SelectTab(TabId(3))), commands)
  }

  @Test
  fun aClosedTabNoLongerTakesClicks() {
    render()
    val whereTheSecondTabWasAndThePlusIsNot = Offset(140f, 24f)
    assertTrue(regions.isClientArea(whereTheSecondTabWasAndThePlusIsNot.x, whereTheSecondTabWasAndThePlusIsNot.y))
    state = tabs(1)
    render()
    assertFalse(regions.isClientArea(whereTheSecondTabWasAndThePlusIsNot.x, whereTheSecondTabWasAndThePlusIsNot.y))
  }

  @Test
  fun theCrossAndThePlusLineUpWithTheMiddleOfTheCapitals() {
    val shot = ImageComposeScene(600, 80, Density(2f)) {
      TabBar(tabs(1).copy(terminals = mapOf(TerminalId(1) to TerminalInfo(process = "HHHH"))).tabBarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize())
    }
    try {
      val bitmap = Bitmap.makeFromImage(shot.render())
      fun inkCenter(columns: IntRange): Float {
        val rows = (0 until bitmap.height).filter { y -> columns.any { x -> brightness(bitmap.getColor(x, y)) > 0.4f } }
        return (rows.first() + rows.last()) / 2f
      }
      val capitals = inkCenter(70..128)
      assertEquals(capitals, inkCenter(152..172), 1f, "cross")
      assertEquals(capitals, inkCenter(215..245), 1f, "plus")
    } finally {
      shot.close()
    }
  }

  private fun shot(state: AppState): Bitmap {
    val scene = ImageComposeScene(600, 40, Density(1f)) { TabBar(state.tabBarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    try {
      return Bitmap.makeFromImage(scene.render())
    } finally {
      scene.close()
    }
  }

  // One-pixel columns inked all through the middle half with chrome on both sides: the separators, not the edges of the active tab or a letter.
  private fun separators(bitmap: Bitmap): List<Int> {
    val chrome = opaque(Theme.DEFAULT.chrome)
    return (1 until bitmap.width - 1).filter { x ->
      (12..28).all { y -> bitmap.getColor(x, y) != chrome && bitmap.getColor(x - 1, y) == chrome && bitmap.getColor(x + 1, y) == chrome }
    }
  }

  @Test
  fun aLineSeparatesTwoTabsThatAreNotShown() {
    assertEquals(1, separators(shot(tabs(3))).size)
  }

  @Test
  fun noLineIsDrawnBesideTheTabOnScreen() {
    val middleShown = tabs(3).let { it.copy(workspaces = it.workspaces.map { workspace -> workspace.copy(activeTab = TabId(2)) }) }
    assertEquals(emptyList(), separators(shot(middleShown)))
  }

  @Test
  fun anAgentTabShowsTheAgentsIconAndAShellTabAPrompt() {
    val claude = TerminalInfo(process = "2.1.332", foregroundIsShell = false, agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1))
    val state = tabs(2).let { it.copy(terminals = it.terminals + (TerminalId(1) to claude)) }
    val bitmap = shot(state)
    val chrome = opaque(Theme.DEFAULT.chrome)
    val iconColumns = 12 until 24
    fun inked(columns: IntRange) = columns.flatMap { x -> (0 until 40).map { y -> bitmap.getColor(x, y) } }
    val orange = inked(iconColumns).any { (it shr 16 and 0xFF) - (it and 0xFF) > 80 }
    assertTrue(orange, "Claude Code's icon in the first tab")
    val secondTab = (0 until 600).first { x -> x > 40 && bitmap.getColor(x, 39) == chrome && bitmap.getColor(x - 1, 39) != chrome }
    assertTrue(inked(secondTab + 12 until secondTab + 24).any { it != chrome }, "a prompt mark in the second tab")
  }

  private fun brightness(color: Int): Float = maxOf(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF) / 255f

  @Test
  fun drawsTheTabBarForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    fun agent(app: String, title: String) = TerminalInfo(
      title = title,
      process = app,
      foregroundIsShell = false,
      agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", app, "", ""), 1),
    )
    val review = tabs(4).let {
      it.copy(terminals = it.terminals + (TerminalId(2) to agent("claude-code", "✳ Show the active agent")) + (TerminalId(4) to agent("codex", "Create hello.txt with hi | nikol")))
    }
    for ((name, theme) in listOf("tab-bar" to Theme.DEFAULT, "tab-bar-light" to Theme.LIGHT)) {
      val shot = ImageComposeScene(1400, 80, Density(2f)) {
        TabBar(review.copy(workspaces = review.workspaces.map { it.copy(activeTab = TabId(2)) }).tabBarModel(), theme, {}, Modifier.fillMaxSize())
      }
      try {
        File(directory, "$name.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }

  @Test
  fun aLongNameWidensItsTabUpToTheLimit() {
    state = tabs(2).let { it.copy(terminals = it.terminals + (TerminalId(1) to TerminalInfo(process = "a-program-with-a-long-name"))) }
    render()
    click(Offset(150f, 24f))
    click(Offset(230f, 24f))
    assertEquals(listOf<Command>(Command.SelectTab(TabId(1)), Command.SelectTab(TabId(2))), commands)
    assertFalse(regions.isClientArea(340f, 24f))
  }

  // The header lens's tree that places each button in turn, as Nikol's own header lens does.
  private fun bar(vararg buttons: HeaderButton) =
    HeaderBar(LensNode.Row(buttons.map { LensNode.HeaderButton(it.id) }, align = RowAlign.CENTER), buttons.associateBy { it.id })

  @Test
  fun theHeaderLensPlacesTheButtonsInItsOrderBesideItsOwnParts() {
    val plan = HeaderButton("timeline", LensButton(label = "Plan"), selected = false, Command.TogglePanel, isPopup = false)
    val own = LensNode.Button("own", listOf(LensNode.Text("Own", grow = false)))
    fun lastClicked(parts: List<LensNode>): Pair<List<Command>, List<String>> {
      header = HeaderBar(LensNode.Row(parts, align = RowAlign.CENTER), mapOf(plan.id to plan))
      render()
      commands.clear()
      headerClicks.clear()
      // The header ends at the right end of the tab bar, so its last part is under the last pixels before the end's padding.
      click(Offset(585f, 20f))
      return commands.toList() to headerClicks.toList()
    }
    assertEquals(emptyList<Command>() to listOf("own"), lastClicked(listOf(LensNode.HeaderButton("timeline"), own)))
    assertEquals(listOf<Command>(Command.TogglePanel) to emptyList(), lastClicked(listOf(own, LensNode.HeaderButton("timeline"))))
  }

  @Test
  fun aHeaderButtonTakesTheLabelTheHeaderLensGivesIt() {
    val inbox = HeaderButton("inbox", LensButton(label = "Inbox"), selected = false, Command.ToggleSide("inbox"), isPopup = false)
    fun ink(node: LensNode.HeaderButton): Int {
      header = HeaderBar(LensNode.Row(listOf(node), align = RowAlign.CENTER), mapOf(inbox.id to inbox))
      time += 16_000_000
      val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(time))
      val background = bitmap.getColor(300, 20)
      return (300 until bitmap.width).count { x -> (0 until bitmap.height).any { y -> bitmap.getColor(x, y) != background } }
    }
    assertTrue(ink(LensNode.HeaderButton("inbox", label = "A much longer")) > ink(LensNode.HeaderButton("inbox")))
  }

  @Test
  fun aHeaderButtonWithNothingToShowOrNothingToOpenIsLeftOut() {
    val bare = HeaderButton("containers", null, selected = false, Command.TogglePopup("containers"), isPopup = true)
    header = HeaderBar(LensNode.Row(listOf(LensNode.HeaderButton("containers"), LensNode.HeaderButton("gone", label = "Gone")), align = RowAlign.CENTER), mapOf(bare.id to bare))
    render()
    click(Offset(585f, 20f))
    assertEquals(emptyList(), commands)
  }

  @Test
  fun aLensNamedLikeTheHeadersOwnRegionLeavesTheHeaderClickable() {
    val lens = HeaderButton("lens", LensButton(label = "Lens"), selected = false, Command.TogglePanel, isPopup = false)
    header = HeaderBar(LensNode.Row(listOf(LensNode.Spacer(100), LensNode.HeaderButton("lens")), align = RowAlign.CENTER), mapOf(lens.id to lens))
    render()
    assertTrue(regions.isClientArea(470f, 20f))
  }

  @Test
  fun theHeaderTakesAtMostHalfOfTheTabBar() {
    val wide = HeaderButton("wide", LensButton(label = "Wide"), selected = false, Command.TogglePanel, isPopup = false)
    header = HeaderBar(LensNode.Row(listOf(LensNode.Spacer(200), LensNode.Spacer(200), LensNode.HeaderButton("wide")), align = RowAlign.CENTER), mapOf(wide.id to wide))
    render()
    click(newTab)
    assertEquals(listOf<Command>(Command.OpenNewTabMenu), commands)
    assertFalse(regions.isClientArea(290f, 20f))
  }

  @Test
  fun aHeaderButtonSitsAtTheRightEndAndRunsItsCommand() {
    header = bar(HeaderButton("containers", LensButton(icon = "play", label = "Box"), selected = false, Command.TogglePopup("containers"), isPopup = true))
    render()
    click(Offset(570f, 20f))
    assertEquals(listOf<Command>(Command.TogglePopup("containers")), commands)
    commands.clear()
    click(newTab)
    assertEquals(listOf<Command>(Command.OpenNewTabMenu), commands)
  }

  @Test
  fun aHeaderButtonIsNotADragOfTheWindow() {
    header = bar(HeaderButton("timeline", LensButton(label = "Plan"), selected = true, Command.TogglePanel, isPopup = false))
    render()
    assertTrue(regions.isClientArea(570f, 20f))
  }

  @Test
  fun aHeaderButtonDrawsItsSvgIconBeforeItsLabel() {
    val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><rect width="24" height="24" fill="currentColor"/></svg>"""
    fun inkPerColumn(button: LensButton): List<Int> {
      header = bar(HeaderButton("inbox", button, selected = false, Command.TogglePopup("inbox"), isPopup = true))
      time += 16_000_000
      val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(time))
      val background = bitmap.getColor(400, 20)
      return (0 until bitmap.width).map { x -> (0 until bitmap.height).count { y -> bitmap.getColor(x, y) != background } }
    }
    val labelOnly = inkPerColumn(LensButton(label = "Inbox"))
    val withIcon = inkPerColumn(LensButton(icon = "inbox.svg", label = "Inbox", svg = svg))
    // Past the tabs and the plus, so that only the button's columns count.
    val iconStart = (300 until withIcon.size).first { withIcon[it] >= 14 }
    val labelStart = (300 until labelOnly.size).first { labelOnly[it] > 0 }
    assertTrue(iconStart < labelStart, "the icon starts at $iconStart, the label alone at $labelStart")
  }

  @Test
  fun aHeaderButtonShowsTheDotItsLensAsksFor() {
    fun dotted(badge: Boolean): Boolean {
      header = bar(HeaderButton("inbox", LensButton(label = "Inbox"), selected = false, Command.ToggleSide("inbox"), isPopup = false, badge = badge))
      time += 16_000_000
      val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(time))
      val dot = opaque(Theme.DEFAULT.agentMarks.unread)
      return (300 until bitmap.width).any { x -> (0 until bitmap.height).any { y -> bitmap.getColor(x, y) == dot } }
    }
    assertFalse(dotted(badge = false))
    assertTrue(dotted(badge = true))
  }
}
