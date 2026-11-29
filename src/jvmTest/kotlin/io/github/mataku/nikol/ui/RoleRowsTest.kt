package io.github.mataku.nikol.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.input.key.Key
import io.github.mataku.nikol.control.RoleEntry
import io.github.mataku.nikol.run.Role
import io.github.mataku.nikol.run.RoleFields
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RoleRowsTest {
  private class FakeEditor(var roles: Map<String, Role?>) : RoleEditor {
    val saved = ArrayList<Pair<String, RoleFields>>()
    val created = ArrayList<String>()
    val deleted = ArrayList<String>()
    val edited = ArrayList<String>()

    override fun entries() = roles.map { (name, role) -> RoleEntry(name, role, null) }

    override fun save(name: String, fields: RoleFields): String? {
      saved += name to fields
      roles = roles + (name to roles.getValue(name)!!.copy(agent = fields.agent, model = fields.model, effort = fields.effort, description = fields.description))
      return null
    }

    override fun create(name: String): String? {
      if (roles[name] != null) return "$name.md already exists"
      created += name
      roles = roles + (name to Role(name, null, null, null, null, ""))
      return null
    }

    override fun delete(name: String): String? {
      deleted += name
      roles = roles - name
      return null
    }

    override fun edit(name: String) {
      edited += name
    }
  }

  private val editor = FakeEditor(
    linkedMapOf("orchestrator" to null, "review" to Role("review", "codex", "gpt-5", null, "Reviews the change", "Review.")),
  )

  private fun screen() = @androidx.compose.runtime.Composable {
    SettingsScreen(Settings(), SettingsLoad.OK, emptyList(), "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, roleEditor = editor)
  }

  @Test
  fun aMissingOrchestratorCanBeCreatedFromItsRow() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-create-orchestrator").performScrollTo().performClick()
    assertEquals(listOf("orchestrator"), editor.created)
    onAllNodesWithTag("role-create-orchestrator").assertCountEquals(0)
  }

  @Test
  fun aModelIsSavedOnReturnWithTheOtherFieldsKept() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-model-review").performScrollTo().requestFocus()
    onNodeWithTag("role-model-review").performTextReplacement("gpt-5-mini")
    onNodeWithTag("role-model-review").performKeyInput { pressKey(Key.Enter) }
    assertEquals(listOf("review" to RoleFields("codex", "gpt-5-mini", null, "Reviews the change")), editor.saved)
  }

  @Test
  fun theAgentPopupOffersTheAgentsAndTheCallersAgent() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-agent-review").performScrollTo().assertTextEquals("codex").performClick()
    onNodeWithTag("role-agent-review-item-The caller's agent").performClick()
    assertEquals(null, editor.saved.single().second.agent)
  }

  @Test
  fun deletingAsksFirst() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-remove-review").performScrollTo().performClick()
    assertEquals(emptyList(), editor.deleted)
    onNodeWithTag("role-delete-review").performClick()
    assertEquals(listOf("review"), editor.deleted)
  }

  @Test
  fun addingARoleMakesItsFileAndSaysWhyWhenItCannot() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-new-name").performScrollTo().performTextInput("implement")
    onNodeWithTag("role-add").performClick()
    assertEquals(listOf("implement"), editor.created)
    onNodeWithTag("role-new-name").performTextInput("review")
    onNodeWithTag("role-add").performClick()
    onNodeWithText("review.md already exists").assertExists()
  }

  @Test
  fun editOpensTheRolesFile() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    assertEquals(listOf("review"), editor.edited)
  }
}
