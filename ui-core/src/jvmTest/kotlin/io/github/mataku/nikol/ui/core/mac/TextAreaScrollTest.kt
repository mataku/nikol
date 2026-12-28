package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class TextAreaScrollTest {
  private val ground = Color(0xFF202020)

  private fun show(text: String, actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalMacColors provides MacColors.from(Theme.DEFAULT)) {
        Box(Modifier.testTag("ground").size(200.dp, 100.dp).background(ground)) { MacTextArea(text, {}, "area", Modifier.fillMaxSize(), outlined = false, fills = true) }
      }
    }
    waitForIdle()
    actions()
  }

  /** The colors down the field's end edge, where the mark of a text that scrolls is drawn. */
  private fun ComposeUiTest.edge(): List<Color> {
    val map = onNodeWithTag("ground").captureToImage().toPixelMap()
    return (0 until map.height).map { map[map.width - 2, it] }
  }

  // The text goes into an agent's prompt, so the user must be able to tell that the field holds more than it shows.
  @Test
  fun aTextLongerThanTheFieldShowsWhereTheFieldIsInIt() = show((1..60).joinToString("\n") { "line $it" }) {
    val edge = edge()
    val marked = edge.indices.filter { edge[it] != ground }
    assertNotEquals(emptyList(), marked)
    assertEquals(marked.first()..marked.last(), marked.first()..(marked.first() + marked.size - 1), "the mark is one piece")
    assert(marked.size < edge.size / 2) { "the mark of 60 lines in a field of a few is short, not ${marked.size} of ${edge.size}" }
    assert(marked.first() < 4) { "the field shows the start of the text, so the mark is at the top, not at ${marked.first()} of ${edge.size}" }
  }

  @Test
  fun aTextThatFitsHasNoMark() = show("one line") { assertEquals(emptyList(), edge().filter { it != ground }) }
}
