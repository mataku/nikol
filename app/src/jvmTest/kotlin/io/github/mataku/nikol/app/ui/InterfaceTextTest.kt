package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import io.github.mataku.nikol.settings.core.InterfaceType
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

  private fun workspaceNameBounds(text: InterfaceText): DpRect {
    var bounds = DpRect(Dp.Unspecified, Dp.Unspecified, Dp.Unspecified, Dp.Unspecified)
    BundledSidebar(state).use { sidebar ->
      runComposeUiTest {
        setContent { CompositionLocalProvider(LocalInterfaceText provides text) { sidebar.View() } }
        bounds = onNodeWithText("~/src").getBoundsInRoot()
      }
    }
    return bounds
  }

  private fun workspaceNameHeight(size: Int): Dp = workspaceNameBounds(InterfaceText(FontFamily.Default, InterfaceType(size))).let { it.bottom - it.top }

  // The name's node is as wide as its row, so the width of its line is read from the laid-out text instead.
  private fun workspaceNameWidth(letterSpacing: Int): Float {
    var width = Float.NaN
    BundledSidebar(state).use { sidebar ->
      runComposeUiTest {
        setContent { CompositionLocalProvider(LocalInterfaceText provides InterfaceText(FontFamily.Default, InterfaceType(13), letterSpacing)) { sidebar.View() } }
        val results = ArrayList<TextLayoutResult>()
        val _ = onNodeWithText("~/src").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        width = results.single().let { it.getLineRight(0) - it.getLineLeft(0) }
      }
    }
    return width
  }

  @Test
  fun theSidebarFollowsTheInterfaceFontSize() {
    assertTrue(workspaceNameHeight(18) > workspaceNameHeight(13))
  }

  @Test
  fun theSidebarFollowsTheInterfaceLetterSpacing() {
    assertTrue(workspaceNameWidth(10) > workspaceNameWidth(0))
    assertTrue(workspaceNameWidth(-5) < workspaceNameWidth(0))
  }
}
