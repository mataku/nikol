package io.github.mataku.nikol.ui

import io.github.mataku.nikol.chrome.sidebarModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import io.github.mataku.nikol.settings.InterfaceType
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.Theme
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
    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalInterfaceText provides text) {
          Sidebar(state.sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize())
        }
      }
      bounds = onNodeWithText("~/src").getBoundsInRoot()
    }
    return bounds
  }

  private fun workspaceNameHeight(size: Int): Dp = workspaceNameBounds(InterfaceText(FontFamily.Default, InterfaceType(size))).let { it.bottom - it.top }

  private fun workspaceNameWidth(letterSpacing: Int): Dp =
    workspaceNameBounds(InterfaceText(FontFamily.Default, InterfaceType(13), letterSpacing)).let { it.right - it.left }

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
