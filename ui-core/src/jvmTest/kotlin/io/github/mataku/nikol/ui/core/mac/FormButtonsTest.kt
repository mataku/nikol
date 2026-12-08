package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FormButtonsTest {
  private val width = 480.dp

  @Test
  fun theProminentButtonEndsTheRowWithCancelBesideItAndTheRestAtTheStart() = runComposeUiTest {
    val clicks = mutableListOf<String>()
    setContent {
      FormButtons(
        cancel = FormButton("Cancel", { clicks += "cancel" }, "cancel"),
        primary = FormButton("Save", { clicks += "save" }, "save"),
        leading = listOf(FormButton("Delete…", { clicks += "delete" }, "delete"), FormButton("Show in Finder", { clicks += "reveal" }, "reveal")),
        modifier = Modifier.width(width),
      )
    }
    val delete = bounds("delete")
    val reveal = bounds("reveal")
    val cancel = bounds("cancel")
    val save = bounds("save")
    assertEquals(0.dp, delete.left)
    assertTrue(delete.right <= reveal.left)
    assertTrue(reveal.right < cancel.left, "the leading buttons keep apart from the answers")
    assertTrue(cancel.right <= save.left)
    assertEquals(width, save.right)
    listOf("delete", "reveal", "cancel", "save").forEach { onNodeWithTag(it).performClick() }
    assertEquals(listOf("delete", "reveal", "cancel", "save"), clicks)
  }

  @Test
  fun withoutAProminentButtonCancelEndsTheRow() = runComposeUiTest {
    setContent { FormButtons(cancel = FormButton("Cancel", {}, "cancel"), modifier = Modifier.width(width)) }
    assertEquals(width, bounds("cancel").right)
  }

  @Test
  fun theProminentButtonIsFilledWithTheAccent() = runComposeUiTest {
    val colors = MacColors.from(Theme.DEFAULT)
    setContent {
      CompositionLocalProvider(LocalMacColors provides colors) {
        FormButtons(cancel = FormButton("Cancel", {}, "cancel"), primary = FormButton("Save", {}, "save"), modifier = Modifier.width(width))
      }
    }
    val save = onNodeWithTag("save").captureToImage().toPixelMap()
    assertEquals(colors.accent, save[4, save.height / 2])
    val cancel = onNodeWithTag("cancel").captureToImage().toPixelMap()
    assertTrue(cancel[4, cancel.height / 2] != colors.accent)
  }

  private fun ComposeUiTest.bounds(tag: String) = onNodeWithTag(tag).getBoundsInRoot()
}
