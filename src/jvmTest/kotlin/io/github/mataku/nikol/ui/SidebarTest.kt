package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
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
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalComposeUiApi::class)
class SidebarTest {
  private val commands = ArrayList<Command>()
  private var state by mutableStateOf(workspaces(2))
  private val scene = ImageComposeScene(200, 300, Density(1f)) {
    Sidebar(state, Theme.DEFAULT, { commands += it }, Modifier.fillMaxSize())
  }
  private var time = 0L

  private val addButton = Offset(181f, 21f)
  private val secondRow = Offset(60f, 42f + 31f * 1.5f)

  private fun workspaces(count: Int) = AppState(
    terminals = (1..count).associate { TerminalId(it) to TerminalInfo(if (it == 1) "~/src" else "") },
    workspaces = (1..count).map { Workspace(WorkspaceId(it), TerminalId(it)) },
    activeWorkspace = WorkspaceId(1),
  )

  private fun render() {
    time += 16_000_000
    scene.render(time)
  }

  private fun click(at: Offset, button: PointerButton) {
    val pressed = if (button == PointerButton.Primary) PointerButtons(isPrimaryPressed = true) else PointerButtons(isSecondaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Move, at)
    scene.sendPointerEvent(PointerEventType.Press, at, buttons = pressed, button = button)
    scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
    render()
  }

  @AfterTest
  fun close() = scene.close()

  @Test
  fun aClickOnARowSelectsItsWorkspace() {
    render()
    click(secondRow, PointerButton.Primary)
    assertEquals(listOf<Command>(Command.SelectWorkspace(WorkspaceId(2))), commands)
  }

  @Test
  fun aRightClickOnARowDoesNotSelectIt() {
    render()
    click(secondRow, PointerButton.Secondary)
    assertEquals(emptyList(), commands)
  }

  @Test
  fun thePlusInTheHeaderCreatesAWorkspace() {
    render()
    click(addButton, PointerButton.Primary)
    assertEquals(listOf<Command>(Command.CreateWorkspace()), commands)
  }

  @Test
  fun theHeaderStaysWhileTheListScrolls() {
    state = workspaces(30)
    render()
    scene.sendPointerEvent(PointerEventType.Move, Offset(60f, 200f))
    scene.sendPointerEvent(PointerEventType.Scroll, Offset(60f, 200f), scrollDelta = Offset(0f, 5f))
    repeat(30) { render() }
    click(secondRow, PointerButton.Primary)
    click(addButton, PointerButton.Primary)
    assertNotEquals<Command>(Command.SelectWorkspace(WorkspaceId(2)), commands.first())
    assertEquals(Command.CreateWorkspace(), commands.last())
  }

  @Test
  fun theHeaderTitleIsNotAButton() {
    render()
    click(Offset(40f, 21f), PointerButton.Primary)
    assertEquals(emptyList(), commands)
  }
}
