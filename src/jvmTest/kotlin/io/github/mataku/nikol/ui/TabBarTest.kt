package io.github.mataku.nikol.ui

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
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.view.TitleBarRegions
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class TabBarTest {
  private val commands = ArrayList<Command>()
  private val regions = TitleBarRegions()
  private var state by mutableStateOf(tabs(2))
  private val scene = ImageComposeScene(600, 40, Density(1f)) {
    CompositionLocalProvider(LocalTitleBarRegions provides regions) {
      TabBar(state, Theme.DEFAULT, { commands += it }, Modifier.fillMaxSize())
    }
  }
  private var time = 0L

  // Short names keep every tab at the 80 px minimum.
  private val firstTab = Offset(30f, 24f)
  private val secondTab = Offset(110f, 24f)
  private val firstClose = Offset(68f, 24f)
  private val newTab = Offset(176f, 24f)
  private val empty = Offset(400f, 20f)

  private fun tabs(count: Int) = AppState(
    terminals = (1..count).associate { TerminalId(it) to TerminalInfo(process = "zsh$it") },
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
    assertEquals(listOf<Command>(Command.CloseTab(TabId(1))), commands)
  }

  @Test
  fun thePlusOpensATab() {
    render()
    click(newTab)
    assertEquals(listOf<Command>(Command.CreateTab), commands)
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
      TabBar(tabs(1).let { it.copy(terminals = mapOf(TerminalId(1) to TerminalInfo(process = "HHHH"))) }, Theme.DEFAULT, {}, Modifier.fillMaxSize())
    }
    try {
      val bitmap = Bitmap.makeFromImage(shot.render())
      fun inkCenter(columns: IntRange): Float {
        val rows = (0 until bitmap.height).filter { y -> columns.any { x -> brightness(bitmap.getColor(x, y)) > 0.4f } }
        return (rows.first() + rows.last()) / 2f
      }
      val capitals = inkCenter(50..104)
      assertEquals(capitals, inkCenter(129..154), 1f, "cross")
      assertEquals(capitals, inkCenter(179..216), 1f, "plus")
    } finally {
      shot.close()
    }
  }

  private fun brightness(color: Int): Float = maxOf(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF) / 255f

  @Test
  fun drawsTheTabBarForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val review = tabs(3).let { it.copy(terminals = it.terminals + (TerminalId(2) to TerminalInfo(process = "claude"))) }
    val shot = ImageComposeScene(1400, 80, Density(2f)) {
      TabBar(review.copy(workspaces = review.workspaces.map { it.copy(activeTab = TabId(2)) }), Theme.DEFAULT, {}, Modifier.fillMaxSize())
    }
    try {
      File(directory, "tab-bar.png").writeBytes(shot.render().encodeToData()!!.bytes)
    } finally {
      shot.close()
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
}
