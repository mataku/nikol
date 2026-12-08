package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.FindBar
import io.github.mataku.nikol.app.state.Overlays
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaneAreaModelTest {
  private val workspace = Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(10))), TabId(1))
  private val state = AppState(workspaces = listOf(workspace), activeWorkspace = workspace.id)

  @Test
  fun theTabOnScreenTakesTheKeyboardWithNothingOverIt() {
    val model = state.paneAreaModel()
    assertEquals(state.splitModel(), model.split)
    assertNull(model.worker)
    assertTrue(model.takesFocus)
    assertNull(model.findBar)
  }

  @Test
  fun theFindBarTakesTheKeyboardFromTheTerminal() {
    val finding = state.copy(overlays = Overlays(find = FindBar(TerminalId(10))))
    val model = finding.paneAreaModel()
    assertFalse(model.takesFocus)
    assertEquals(TerminalId(10), model.findTerminal)
    assertEquals(findBarModel(finding), model.findBar)
  }

  @Test
  fun aTitleChangeLeavesTheModelEqual() {
    val before = state.copy(terminals = mapOf(TerminalId(10) to TerminalInfo(title = "⠋")))
    val after = state.copy(terminals = mapOf(TerminalId(10) to TerminalInfo(title = "⠙")))
    assertEquals(before.paneAreaModel(), after.paneAreaModel())
  }
}
