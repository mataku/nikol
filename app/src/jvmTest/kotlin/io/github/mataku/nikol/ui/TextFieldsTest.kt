package io.github.mataku.nikol.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.chrome.FindBarModel
import io.github.mataku.nikol.chrome.SidebarModel
import io.github.mataku.nikol.chrome.WorkspaceRow
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TextFieldsTest {
  private val commands = ArrayList<Command>()

  @Test
  fun typingInTheFindBarSearchesForTheText() = runComposeUiTest {
    setContent { FindBar(FindBarModel("", "", 0, false), Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }) }
    onNodeWithTag("find-field").performTextInput("abc")
    waitForIdle()
    assertEquals(Command.SetFindQuery("abc"), commands.filterIsInstance<Command.SetFindQuery>().last())
  }

  @Test
  fun aFocusRequestSelectsTheQuerySoThatTypingReplacesIt() = runComposeUiTest {
    var model by mutableStateOf(FindBarModel("old", "", 0, false))
    setContent { FindBar(model, Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }) }
    model = model.copy(focusRequest = 1)
    waitForIdle()
    onNodeWithTag("find-field").performTextInput("new")
    waitForIdle()
    assertEquals(Command.SetFindQuery("new"), commands.filterIsInstance<Command.SetFindQuery>().last())
  }

  private fun renaming() = SidebarModel(listOf(WorkspaceRow(WorkspaceId(1), "work", active = true, renaming = true)), emptyList(), anyWorking = false)

  @Test
  fun returnRenamesTheWorkspaceToWhatWasTypedOverTheSelectedName() = runComposeUiTest {
    setContent { Sidebar(renaming(), Theme.DEFAULT, { commands += it }) }
    waitForIdle()
    onNodeWithTag("workspace-name-field").performTextInput("dev")
    onNodeWithTag("workspace-name-field").performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(listOf<Command>(Command.RenameWorkspace(WorkspaceId(1), "dev")), commands)
  }

  @Test
  fun escapeCancelsTheRename() = runComposeUiTest {
    setContent { Sidebar(renaming(), Theme.DEFAULT, { commands += it }) }
    waitForIdle()
    onNodeWithTag("workspace-name-field").performTextInput("dev")
    onNodeWithTag("workspace-name-field").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(listOf<Command>(Command.CancelRenameWorkspace), commands)
  }
}
