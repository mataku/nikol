package io.github.mataku.nikol.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntOffset
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.NewTab
import io.github.mataku.nikol.app.state.NewTabItem
import io.github.mataku.nikol.app.state.SettingsPage
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NewTabMenuTest {
  private val commands = ArrayList<Command>()

  private fun ComposeUiTest.menu(orchestrator: String = "Claude Code hands work to other agents in new tabs") =
    setContent { NewTabMenu(Theme.DEFAULT, orchestrator, IntOffset.Zero) { commands += it } }

  @Test
  fun choosingAnAgentOpensATabForIt() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-item-codex").performClick()
    assertEquals(listOf<Command>(Command.CreateTab(NewTab.Agent(AgentApp.CODEX))), commands)
  }

  @Test
  fun choosingTheShellOpensAPlainTab() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-item-shell").performClick()
    assertEquals(listOf<Command>(Command.CreateTab(NewTab.Shell)), commands)
  }

  @Test
  fun orchestrateNamesTheAgentItStartsAndOpensItsTab() = runComposeUiTest {
    menu(orchestrator = "Codex hands work to other agents in new tabs")
    onNodeWithTag("new-tab-orchestrator", useUnmergedTree = true).assertTextEquals("Codex hands work to other agents in new tabs")
    onNodeWithTag("new-tab-item-orchestrate").performClick()
    assertEquals(listOf<Command>(Command.CreateTab(NewTab.Orchestrator)), commands)
  }

  @Test
  fun everyIconSitsInTheMiddleOfItsRowAlsoWithANoteUnderTheLabel() = runComposeUiTest {
    menu(orchestrator = "Claude Code hands work to other agents in new tabs, and this note is long enough to need a second line")
    for (item in NewTabItem.entries) {
      val name = item.name.lowercase()
      val row = onNodeWithTag("new-tab-item-$name").fetchSemanticsNode().boundsInRoot
      val icon = onNodeWithTag("new-tab-icon-$name", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      assertEquals(row.center.y, icon.center.y, 1f, name)
    }
  }

  @Test
  fun agentSettingsOpensTheSettings() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-item-settings").performClick()
    assertEquals(listOf<Command>(Command.OpenSettings(SettingsPage.ORCHESTRATION)), commands)
  }

  @Test
  fun theArrowsAndReturnChooseAnItem() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-menu").performKeyInput {
      pressKey(Key.DirectionDown)
      pressKey(Key.DirectionDown)
      pressKey(Key.Enter)
    }
    assertEquals(listOf<Command>(Command.CreateTab(NewTab.Agent(AgentApp.CLAUDE_CODE))), commands)
  }

  @Test
  fun returnWithNothingHighlightedDoesNothing() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-menu").performKeyInput { pressKey(Key.Enter) }
    assertEquals(emptyList(), commands)
  }

  @Test
  fun escapeClosesTheMenu() = runComposeUiTest {
    menu()
    onNodeWithTag("new-tab-menu").performKeyInput { pressKey(Key.Escape) }
    assertEquals(listOf<Command>(Command.CloseNewTabMenu), commands)
  }
}
