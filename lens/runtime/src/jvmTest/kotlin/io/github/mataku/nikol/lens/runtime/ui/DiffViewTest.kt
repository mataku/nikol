package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class DiffViewTest {
  private val diff = "diff --git a/src/a.go b/src/a.go\n--- a/src/a.go\n+++ b/src/a.go\n@@ -7,2 +7,2 @@ func main() {\n keep\n-old line\n+new line\n"

  private fun panel(node: LensNode) = LensPanel("Diff", node, null)

  @Test
  fun aPanelDrawsTheFileTheHunkAndTheLinesWithTheirNumbers() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensShowsDocuments provides true) {
        LensPanelView(panel(LensNode.Diff("src/a.go", diff)), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("new line")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText("src/a.go").assertExists()
    onNodeWithText("@@ -7,2 +7,2 @@ func main() {").assertExists()
    onNodeWithText("old line").assertExists()
    onAllNodes(hasText("8")).fetchSemanticsNodes().let { check(it.size == 2) { "the 8 of the removed and of the added line, found ${it.size}" } }
  }

  @Test
  fun aCutDiffSaysSo() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensShowsDocuments provides true) {
        LensPanelView(panel(LensNode.Diff("a", "@@ -1 +1 @@\n-a\n+b\n", cut = true)), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("b")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText("only its start is here", substring = true).assertExists()
  }

  @Test
  fun aPopupDrawsNoDiff() = runComposeUiTest {
    setContent { LensPanelView(panel(LensNode.Diff("a", diff)), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    waitForIdle()
    onNodeWithText("new line").assertDoesNotExist()
  }
}
