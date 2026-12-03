package io.github.mataku.nikol.ui

import io.github.mataku.nikol.chrome.sidebarModel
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
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class SidebarTest {
  private val commands = ArrayList<Command>()
  private var state by mutableStateOf(workspaces(2))
  private val scene = ImageComposeScene(200, 300, Density(1f)) {
    Sidebar(state.sidebarModel(), Theme.DEFAULT, { commands += it }, Modifier.fillMaxSize())
  }
  private var time = 0L

  private val addButton = Offset(181f, 21f)
  private val secondRow = Offset(60f, 42f + 31f * 1.5f)

  private fun workspaces(count: Int) = AppState(
    terminals = (1..count).associate { TerminalId(it) to TerminalInfo(if (it == 1) "~/src" else "") },
    workspaces = (1..count).map { Workspace(WorkspaceId(it), listOf(Tab(TabId(it), TerminalId(it))), TabId(it)) },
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
    scene.sendPointerEvent(PointerEventType.Move, Offset(60f, 100f))
    scene.sendPointerEvent(PointerEventType.Scroll, Offset(60f, 100f), scrollDelta = Offset(0f, 5f))
    repeat(30) { render() }
    click(secondRow, PointerButton.Primary)
    click(addButton, PointerButton.Primary)
    assertNotEquals<Command>(Command.SelectWorkspace(WorkspaceId(2)), commands.first())
    assertEquals(Command.CreateWorkspace(), commands.last())
  }

  private val bottomRow = Offset(60f, 300f - 16f)
  private val agentRow = Offset(60f, 218f)

  private fun withAgentIn(terminal: Int, state: ProgramStatus.State) = workspaces(2).let { app ->
    val status = ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")
    val info = app.terminals.getValue(TerminalId(terminal))
    app.copy(terminals = app.terminals + (TerminalId(terminal) to info.copy(agent = AgentRecords().report(status, 0))))
  }

  @Test
  fun withoutAgentsTheBottomIsEmpty() {
    render()
    click(bottomRow, PointerButton.Primary)
    assertTrue(commands.isEmpty())
  }

  @Test
  fun withoutAgentsWorkspacesStillTakeOnlyTheUpperHalf() {
    state = workspaces(30)
    render()
    click(Offset(60f, 200f), PointerButton.Primary)
    assertTrue(commands.isEmpty())
  }

  @Test
  fun aClickOnAnAgentShowsItsTab() {
    state = withAgentIn(2, ProgramStatus.State.WORKING)
    render()
    click(agentRow, PointerButton.Primary)
    assertEquals(listOf<Command>(Command.SelectTab(TabId(2))), commands)
  }

  @Test
  fun agentsTakeTheLowerHalf() {
    state = withAgentIn(2, ProgramStatus.State.WORKING)
    render()
    click(Offset(60f, 190f), PointerButton.Primary)
    assertEquals(listOf<Command>(Command.SelectWorkspace(WorkspaceId(2))), commands)
  }

  @Test
  fun drawsTheAgentsListForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    fun records(vararg reports: ProgramStatus) = reports.foldIndexed(AgentRecords()) { i, records, status -> records.report(status, i.toLong()) }
    fun status(state: ProgramStatus.State, id: String = "", message: String = "", app: String = "claude-code") =
      ProgramStatus(state, ProgramStatus.Kind.PERMISSION, null, id, if (id.isEmpty()) app else "", "", message)
    val agents = listOf(
      records(status(ProgramStatus.State.WORKING), status(ProgramStatus.State.IDLE, "explore")),
      records(status(ProgramStatus.State.BLOCKED, message = "approve Write: src/main.kt")),
      records(status(ProgramStatus.State.DONE, app = "codex"), status(ProgramStatus.State.DONE, "test-runner")),
      records(status(ProgramStatus.State.ERROR, app = "cargo")),
    )
    val titles = listOf("✳ Fix the login bug", "⠂ Add OSC 7 support", "Codex", "cargo")
    val review = AppState(
      terminals = agents.indices.associate {
        TerminalId(it + 1) to TerminalInfo(title = titles[it], directory = "/Users/me/src/project${it + 1}", agent = agents[it])
      },
      workspaces = agents.indices.map { Workspace(WorkspaceId(it + 1), listOf(Tab(TabId(it + 1), TerminalId(it + 1))), TabId(it + 1)) },
      activeWorkspace = WorkspaceId(1),
    )
    for ((name, theme) in listOf("sidebar" to Theme.DEFAULT, "sidebar-light" to Theme.LIGHT, "sidebar-dark" to Theme.DARK)) {
      val shot = ImageComposeScene(400, 1200, Density(2f)) { Sidebar(review.sidebarModel(), theme, {}, Modifier.fillMaxSize()) }
      try {
        File(directory, "$name.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }

  @Test
  fun theActiveRowHasRoundedCorners() {
    val bitmap = Bitmap.makeFromImage(scene.render(16_000_000))
    val highlight = bitmap.getColor(100, 57)
    assertNotEquals(highlight, bitmap.getColor(6, 42))
    assertEquals(highlight, bitmap.getColor(9, 57))
  }

  @Test
  fun theHeaderTitleIsNotAButton() {
    render()
    click(Offset(40f, 21f), PointerButton.Primary)
    assertEquals(emptyList(), commands)
  }
}
