package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedAgent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppStoreResumeTest {
  private val host = FakeHost()
  private val store = AppStore(host, FakeClipboard()) {}
  private val state get() = store.state.value
  private val session = "3ebfc2a0-dbc3-4249-8cba-0368c2577591"
  private val agent = SavedAgent("claude-code", session, title = "Fix the build")

  private fun workspace(): WorkspaceId {
    store.run(Command.CreateWorkspace())
    return state.activeWorkspace!!
  }

  private fun resume(directory: String, workspace: WorkspaceId?) = store.run(Command.ResumeAgent(agent, directory, workspace, "History"))

  @Test
  fun resumesTheSessionInANewTabOfTheGivenWorkspaceAndShowsIt() {
    val first = workspace()
    workspace()
    resume("/Users/me/src/nikol", first)
    assertEquals(first, state.activeWorkspace)
    val tabs = state.workspaces.single { it.id == first }.tabs
    assertEquals(2, tabs.size)
    val terminal = state.active!!
    assertEquals(tabs.last().terminal, terminal)
    assertEquals("/Users/me/src/nikol", host.directories[terminal])
    assertEquals("claude --resume $session\r", host.inputs[terminal])
  }

  // Saved as a restored agent, so that a quit before the agent reports still resumes it at the next launch.
  @Test
  fun theNewTabKeepsTheAgentAndItsTitleUntilTheAgentReports() {
    val first = workspace()
    resume("/Users/me/src/nikol", first)
    val info = state.terminals.getValue(state.active!!)
    assertEquals(agent, info.restoredAgent)
    assertEquals("Fix the build", info.restoredTitle?.title)
  }

  @Test
  fun withoutAWorkspaceTheSessionOpensInANewOne() {
    val first = workspace()
    resume("/Users/me/src/api", null)
    assertEquals(2, state.workspaces.size)
    val opened = state.workspaces.last()
    assertEquals(opened.id, state.activeWorkspace)
    assertTrue(first != opened.id)
    assertEquals("/Users/me/src/api", host.directories[opened.activeTerminal])
    assertEquals("claude --resume $session\r", host.inputs[opened.activeTerminal])
  }

  @Test
  fun aWorkspaceThatHasGoneOpensANewOne() {
    workspace()
    resume("/Users/me/src/api", WorkspaceId(99))
    assertEquals(2, state.workspaces.size)
    assertEquals(state.workspaces.last().id, state.activeWorkspace)
  }
}
