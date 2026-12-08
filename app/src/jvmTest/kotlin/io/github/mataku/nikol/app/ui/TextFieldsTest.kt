package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.chrome.FindBarModel
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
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
}
