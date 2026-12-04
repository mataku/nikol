package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ModTextFieldTest {
  private val ends = ArrayList<String>()
  private val focus = ArrayList<Boolean>()
  private val host = ModTextFieldHost(
    submit = { id, text, byUser -> ends += "submit $id $text${if (byUser) "" else " (gone)"}" },
    cancel = { id -> ends += "cancel $id" },
    focused = { focus += it },
  )
  private val field = ModNode.TextField("rename:1", "work")

  private fun tree(shown: Boolean) = ModPanel("Sidebar", ModNode.Column(if (shown) listOf(field) else listOf(ModNode.Text("work"))), error = null)

  @Test
  fun enterSubmitsWhatWasTypedOverTheSelectedValue() = runComposeUiTest {
    setContent { CompositionLocalProvider(LocalModTextField provides host) { ModPanelView(tree(true), Theme.DEFAULT, {}, Modifier.fillMaxSize()) } }
    waitForIdle()
    onNodeWithTag("mod-text-field").performTextInput("dev")
    onNodeWithTag("mod-text-field").performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(listOf("submit rename:1 dev"), ends)
  }

  @Test
  fun escapeCancels() = runComposeUiTest {
    setContent { CompositionLocalProvider(LocalModTextField provides host) { ModPanelView(tree(true), Theme.DEFAULT, {}, Modifier.fillMaxSize()) } }
    waitForIdle()
    onNodeWithTag("mod-text-field").performTextInput("dev")
    onNodeWithTag("mod-text-field").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(listOf("cancel rename:1"), ends)
  }

  // The window keeps the terminal from taking the keyboard back while the field has it, and gives it back once the field ends.
  @Test
  fun theFieldSaysWhileItHasTheKeyboardAndEndsOnceWhenItGoes() = runComposeUiTest {
    var shown by mutableStateOf(true)
    setContent { CompositionLocalProvider(LocalModTextField provides host) { ModPanelView(tree(shown), Theme.DEFAULT, {}, Modifier.fillMaxSize()) } }
    waitForIdle()
    onNodeWithTag("mod-text-field").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    shown = false
    waitForIdle()
    assertEquals(listOf("cancel rename:1"), ends)
    assertEquals(listOf(true, false), focus)
  }

  // A field scrolled out of the list never had the keyboard, and would otherwise leave it with nobody.
  @Test
  fun aFieldThatGoesBeforeItEndsSubmitsWhatItHolds() = runComposeUiTest {
    var shown by mutableStateOf(true)
    setContent { CompositionLocalProvider(LocalModTextField provides host) { ModPanelView(tree(shown), Theme.DEFAULT, {}, Modifier.fillMaxSize()) } }
    waitForIdle()
    shown = false
    waitForIdle()
    // Whether the user ended it is decided by the runtime, from whether the tree it shows still holds the field: the focus may leave before the field is disposed.
    assertEquals(listOf("submit rename:1 work"), ends.map { it.removeSuffix(" (gone)") })
    assertEquals(false, focus.last())
  }

  @Test
  fun noFieldShowsWhereNothingTakesItsText() = runComposeUiTest {
    setContent { ModPanelView(tree(true), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onAllNodesWithTag("mod-text-field").assertCountEquals(0)
  }
}
