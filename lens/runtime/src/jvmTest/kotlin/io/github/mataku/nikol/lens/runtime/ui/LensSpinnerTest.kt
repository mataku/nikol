package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.hasSpinner
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LensSpinnerTest {
  private val spinners = LensNode.Column(listOf(LensNode.Spinner(12), LensNode.Spinner(12), LensNode.Spinner(12)))

  // Each spinner on its own timer would make a redraw of the window for each working agent, every step.
  @Test
  fun everySpinnerOfATreeTurnsWithTheStepsItIsGiven() {
    val steps = mutableIntStateOf(0)
    val scene = ImageComposeScene(120, 120, Density(1f)) {
      CompositionLocalProvider(LocalLensSpinSteps provides steps) {
        LensPanelView(LensPanel("Agents", spinners, error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    try {
      val first = scene.render(0).encodeToData()!!.bytes
      val later = scene.render(2_000_000_000L).encodeToData()!!.bytes
      assertContentEquals(first, later)
      steps.intValue = 2
      val stepped = scene.render(2_100_000_000L).encodeToData()!!.bytes
      assertFalse(first.contentEquals(stepped))
    } finally {
      scene.close()
    }
  }

  @Test
  fun aTreeSaysWhetherItHoldsASpinner() {
    assertTrue(hasSpinner(LensNode.Column(listOf(LensNode.Button("a", listOf(LensNode.Row(listOf(LensNode.Spinner(12)))))))))
    assertFalse(hasSpinner(LensNode.Column(listOf(LensNode.Text("idle")))))
  }
}
