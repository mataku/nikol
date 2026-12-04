package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkdownViewTest {
  private fun panel(node: ModNode) = ModPanel("Markdown", node, null)

  @Test
  fun aPanelDrawsTheDocument() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalModShowsMarkdown provides true) {
        ModPanelView(panel(ModNode.Markdown("doc", "# Title\n\nSome **bold** text\n\n- item")), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Title")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText("Some bold text").assertExists()
    onNodeWithText("item").assertExists()
  }

  @Test
  fun aCutDocumentSaysSo() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalModShowsMarkdown provides true) {
        ModPanelView(panel(ModNode.Markdown("doc", "text", cut = true)), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("text")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText("only its start is here", substring = true).assertExists()
  }

  @Test
  fun aPopupDrawsNoDocument() = runComposeUiTest {
    setContent { ModPanelView(panel(ModNode.Markdown("doc", "# Title")), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    waitForIdle()
    onNodeWithText("Title").assertDoesNotExist()
  }

  @Test
  fun aSideClosesFromTheCrossInItsHeader() = runComposeUiTest {
    var closed = 0
    setContent { ModPanelView(panel(ModNode.Text("hi")), Theme.DEFAULT, {}, Modifier.fillMaxSize(), onClose = { closed++ }) }
    onNodeWithTag("mod-close").performClick()
    assertEquals(1, closed)
  }

  @Test
  fun aPanelWithoutAWayToCloseHasNoCross() = runComposeUiTest {
    setContent { ModPanelView(panel(ModNode.Text("hi")), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onNodeWithTag("mod-close").assertDoesNotExist()
  }
}
