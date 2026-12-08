package io.github.mataku.nikol.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ShortcutListTest {
  private val commands = ArrayList<Command>()

  @Test
  fun typingFiltersTheListAndReturnRunsTheFirstMatch() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    onNodeWithTag("shortcut-filter").performTextInput("split")
    waitForIdle()
    onAllNodesWithTag("shortcut-row").assertCountEquals(2)
    onNodeWithTag("shortcut-filter").performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(listOf(Command.HideShortcuts, Command.SplitPane(Axis.HORIZONTAL, null)), commands)
  }

  @Test
  fun downMovesTheSelectionBeforeReturn() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    onNodeWithTag("shortcut-filter").performTextInput("split")
    waitForIdle()
    onNodeWithTag("shortcut-filter").performKeyInput {
      pressKey(Key.DirectionDown)
      pressKey(Key.Enter)
    }
    waitForIdle()
    assertEquals(listOf(Command.HideShortcuts, Command.SplitPane(Axis.VERTICAL, null)), commands)
  }

  @Test
  fun clickingARowRunsIt() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    onNodeWithTag("shortcut-filter").performTextInput("new tab")
    waitForIdle()
    onNodeWithTag("shortcut-row").performClick()
    waitForIdle()
    assertEquals(listOf(Command.HideShortcuts, Command.CreateTab()), commands)
  }

  @Test
  fun aQueryWithoutMatchesSaysSo() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    onNodeWithTag("shortcut-filter").performTextInput("zzz")
    waitForIdle()
    onNodeWithTag("shortcut-none").assertIsDisplayed()
    onNodeWithTag("shortcut-filter").performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(emptyList(), commands)
  }

  @Test
  fun escapeClosesTheList() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    onNodeWithTag("shortcut-filter").requestFocus().performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(listOf<Command>(Command.HideShortcuts), commands)
  }

  @Test
  fun theLastRowCanBeReachedWithTheArrows() = runComposeUiTest {
    setContent { ShortcutList(KeyMap.DEFAULT, Theme.DEFAULT, 0.dp) { commands += it } }
    waitForIdle()
    onNodeWithTag("shortcut-filter").requestFocus().performKeyInput { repeat(60) { pressKey(Key.DirectionDown) } }
    waitForIdle()
    onNodeWithText("Quit").assertIsDisplayed()
  }
}
