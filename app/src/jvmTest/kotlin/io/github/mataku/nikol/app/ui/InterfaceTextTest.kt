package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.ui.core.InterfaceText
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class InterfaceTextTest {
  private val state = AppState(
    terminals = mapOf(TerminalId(1) to TerminalInfo("~/src")),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
    activeWorkspace = WorkspaceId(1),
  )

  // The name's node is as wide as its row, so the width of its line is read from the laid-out text instead.
  private fun workspaceNameWidth(letterSpacing: Int): Float {
    var width = Float.NaN
    BundledSidebar(state).use { sidebar ->
      runComposeUiTest {
        setContent { CompositionLocalProvider(LocalInterfaceText provides InterfaceText(FontFamily.Default, letterSpacing)) { sidebar.View() } }
        val results = ArrayList<TextLayoutResult>()
        val _ = onNodeWithText("~/src").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        width = results.single().let { it.getLineRight(0) - it.getLineLeft(0) }
      }
    }
    return width
  }

  @Test
  fun theSidebarFollowsTheInterfaceLetterSpacing() {
    assertTrue(workspaceNameWidth(10) > workspaceNameWidth(0))
    assertTrue(workspaceNameWidth(-5) < workspaceNameWidth(0))
  }
}
