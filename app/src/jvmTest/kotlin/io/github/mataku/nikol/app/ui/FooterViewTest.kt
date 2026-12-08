package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.TextStyle
import io.github.mataku.nikol.settings.core.terminal.Theme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FooterViewTest {
  private val tree = LensNode.Row(
    listOf(
      LensNode.Row(listOf(LensNode.Icon("branch", size = 12, color = "dim"), LensNode.Text("develop", style = TextStyle.DIM, grow = false)), gap = 4, height = 16),
      LensNode.Fill,
      LensNode.Button("tab.create", listOf(LensNode.Row(listOf(LensNode.Text("⌘T", style = TextStyle.DIM, grow = false), LensNode.Text("New tab", style = TextStyle.DIM, grow = false)), gap = 4, height = 16))),
    ),
    gap = 12,
    height = 16,
  )

  @Test
  fun theBarIsOneLineHighWithTheBranchLeftAndTheShortcutRight() = runComposeUiTest {
    val clicks = mutableListOf<String>()
    setContent { Box(Modifier.width(600.dp)) { FooterView(LensPanel("Footer", tree, null), Theme.DEFAULT, { clicks += it }) } }
    onNodeWithTag("footer").assertHeightIsEqualTo(FOOTER_HEIGHT)
    val branch = onNodeWithText("develop").getBoundsInRoot()
    val shortcut = onNodeWithText("New tab").getBoundsInRoot()
    assertTrue(branch.left < 100.dp, "branch at ${branch.left}")
    assertTrue(shortcut.right > 550.dp, "shortcut ends at ${shortcut.right}")
    onNodeWithText("New tab").performClick()
    assertEquals(listOf("tab.create"), clicks)
  }

  @Test
  fun theBarStaysWhenTheLensDrawsNothing() = runComposeUiTest {
    setContent { FooterView(LensPanel("Footer", null, null), Theme.DEFAULT, {}) }
    onNodeWithTag("footer").assertHeightIsEqualTo(FOOTER_HEIGHT)
  }

  @Test
  fun drawsTheFooterForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    for ((name, theme) in listOf("footer" to Theme.DEFAULT, "footer-light" to Theme.LIGHT)) {
      val shot = ImageComposeScene(1200, 64, Density(2f)) { FooterView(LensPanel("Footer", tree, null), theme, {}) }
      try {
        File(directory, "$name.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }
}
