package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AlertComposableTest {
  private val asked = ArrayList<AlertQuestion>()
  private val answers = ArrayList<(Boolean) -> Unit>()
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    answers += onAnswer
  }

  @Test
  fun aNewWordingForTheSameThingDoesNotAskAgain() = runComposeUiTest {
    var name by mutableStateOf("Claude Code")
    setContent { CompositionLocalProvider(LocalAlerts provides alerts) { Alert("tab-1", AlertQuestion("Close $name?", "", "Close"), {}, {}) } }
    waitForIdle()
    name = "fish"
    waitForIdle()
    assertEquals(1, asked.size)
  }

  @Test
  fun anAnswerAfterTheAlertLeftIsDropped() = runComposeUiTest {
    var shown by mutableStateOf(true)
    var confirmed = 0
    setContent {
      CompositionLocalProvider(LocalAlerts provides alerts) {
        if (shown) Alert("tab-1", AlertQuestion("Close?", "", "Close"), { confirmed++ }, {})
      }
    }
    waitForIdle()
    shown = false
    waitForIdle()
    answers.single()(true)
    assertEquals(0, confirmed)
  }
}
