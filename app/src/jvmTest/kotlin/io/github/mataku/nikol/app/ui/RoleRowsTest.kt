package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.control.RoleEditor
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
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
import io.github.mataku.nikol.app.control.RoleEntry
import io.github.mataku.nikol.app.control.Presence
import io.github.mataku.nikol.app.control.RoleTemplates
import io.github.mataku.nikol.app.control.SetCopy
import io.github.mataku.nikol.app.control.TemplateFile
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.Alerts
import io.github.mataku.nikol.ui.core.mac.LocalAlerts
import androidx.compose.runtime.CompositionLocalProvider
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.RoleFields
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.state.SettingsPage
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RoleRowsTest {
  private class FakeEditor(var roles: Map<String, Role?>) : RoleEditor {
    val saved = ArrayList<Pair<String, RoleFields>>()
    val created = ArrayList<String>()
    val deleted = ArrayList<String>()
    val revealed = ArrayList<String>()

    var reads = 0

    override fun entries(): List<RoleEntry> {
      reads++
      return roles.map { (name, role) -> RoleEntry(name, role, null) }
    }

    var failSaves = 0

    override fun save(name: String, change: (RoleFields) -> RoleFields): String? {
      if (failSaves > 0) {
        failSaves--
        return "$name.md cannot be written (disk full)"
      }
      val fields = change(roles.getValue(name)!!.let { RoleFields(it.agent, it.model, it.effort, it.description) })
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

    var revealProblem: String? = null

    override fun reveal(name: String): String? {
      revealed += name
      return revealProblem
    }

    var templatesShown = 0

    override fun showTemplates(): String? {
      templatesShown++
      return null
    }

    var presence: Map<String, Presence> = emptyMap()
    val copied = ArrayList<String>()

    override fun templateFiles(set: String): List<TemplateFile> =
      RoleTemplates.NAMES.map { TemplateFile(it, "$set $it", presence[it] ?: Presence.MISSING) }

    override fun copySet(set: String): SetCopy {
      copied += set
      val kept = RoleTemplates.NAMES.filter { presence[it] != null }
      val added = RoleTemplates.NAMES - kept.toSet()
      roles = roles + added.associateWith { Role(it, null, null, null, "$set $it", "Work.") }
      return SetCopy(added, kept, null)
    }
  }

  // The roles are read and written on another thread, which waitUntil's own second may not reach on a loaded machine.
  private fun ComposeUiTest.awaitUntil(condition: () -> Boolean) = waitUntil(timeoutMillis = 10_000, condition = condition)

  private val editor = FakeEditor(
    linkedMapOf("orchestrator" to null, "review" to Role("review", "codex", "gpt-5", null, "Reviews the change", "Review.")),
  )

  private fun ComposeUiTest.showScreen() {
    setContent(screen())
    awaitUntil { onAllNodesWithTag("role-edit-review").fetchSemanticsNodes().isNotEmpty() }
  }

  private val asked = ArrayList<AlertQuestion>()
  private var answer = true
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    onAnswer(answer)
  }

  private fun screen() = @androidx.compose.runtime.Composable {
    CompositionLocalProvider(LocalAlerts provides alerts) { SettingsScreen(Settings(), SettingsLoad.OK, emptyList(), "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, orchestration = OrchestrationInputs(roleEditor = editor), initialPane = SettingsPage.ORCHESTRATION) }
  }

  @Test
  fun aMissingOrchestratorCanBeCreatedFromItsRow() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-create-orchestrator").performScrollTo().performClick()
    awaitUntil { onAllNodesWithTag("role-create-orchestrator").fetchSemanticsNodes().isEmpty() }
    assertEquals(listOf("orchestrator"), editor.created)
  }

  @Test
  fun editingInTheSheetSavesOnlyOnSaveWithTheOtherFieldsKept() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    onNodeWithTag("sheet-model").performTextReplacement("gpt-5-mini")
    assertEquals(emptyList(), editor.saved)
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { onAllNodesWithTag("role-sheet").fetchSemanticsNodes().isEmpty() }
    assertEquals(listOf("review" to RoleFields("codex", "gpt-5-mini", null, "Reviews the change")), editor.saved)
  }

  @Test
  fun aLineBreakTypedInASheetFieldIsLeftOut() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    onNodeWithTag("sheet-model").performTextReplacement("gpt\n-5")
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { editor.saved.isNotEmpty() }
    assertEquals("gpt-5", editor.saved.single().second.model)
  }

  @Test
  fun cancellingTheSheetSavesNothing() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    onNodeWithTag("sheet-model").performTextReplacement("gpt-5-mini")
    onNodeWithTag("sheet-cancel").performClick()
    onAllNodesWithTag("role-sheet").assertCountEquals(0)
    assertEquals(emptyList(), editor.saved)
  }

  @Test
  fun theSheetsAgentPopupOffersTheAgentsAndTheCallersAgent() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    onNodeWithTag("sheet-agent").assertTextEquals("codex").performClick()
    onNodeWithTag("sheet-agent-item-The caller's agent").performClick()
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { editor.saved.isNotEmpty() }
    assertEquals(null, editor.saved.single().second.agent)
  }

  @Test
  fun deletingAsksFirstAndACancelKeepsTheRole() = runComposeUiTest {
    showScreen()
    answer = false
    onNodeWithTag("role-remove-review").performScrollTo().performClick()
    waitForIdle()
    assertEquals(listOf(deleteRoleQuestion("review")), asked)
    assertEquals(emptyList(), editor.deleted)
    answer = true
    onNodeWithTag("role-remove-review").performClick()
    awaitUntil { editor.deleted.isNotEmpty() }
    assertEquals(listOf("review"), editor.deleted)
  }

  @Test
  fun addingARoleMakesItsFileWithItsFieldsAndSaysWhyWhenItCannot() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-add").performScrollTo().performClick()
    onNodeWithTag("sheet-name").performTextInput("implement")
    onNodeWithTag("sheet-description").performTextInput("Writes the code")
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { onAllNodesWithTag("role-edit-implement").fetchSemanticsNodes().isNotEmpty() }
    assertEquals(listOf("implement"), editor.created)
    assertEquals("Writes the code", editor.saved.single().second.description)
    onNodeWithTag("role-add").performClick()
    onNodeWithTag("sheet-name").performTextInput("review")
    onNodeWithTag("sheet-save").performClick()
    onNodeWithTag("sheet-problem").assertTextEquals("review.md already exists")
    assertEquals(listOf("implement"), editor.created)
  }

  @Test
  fun aNewRoleWhoseFieldsFailedToSaveIsSavedAgainRatherThanMadeAgain() = runComposeUiTest {
    showScreen()
    editor.failSaves = 1
    onNodeWithTag("role-add").performScrollTo().performClick()
    onNodeWithTag("sheet-name").performTextInput("implement")
    onNodeWithTag("sheet-description").performTextInput("Writes the code")
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { onAllNodesWithTag("sheet-problem").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("sheet-save").performClick()
    awaitUntil { onAllNodesWithTag("role-sheet").fetchSemanticsNodes().isEmpty() }
    assertEquals(listOf("implement"), editor.created)
    assertEquals("Writes the code", editor.saved.single().second.description)
  }

  @Test
  fun theTemplatesOpenFromTheRolesSection() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-templates").performScrollTo().performClick()
    awaitUntil { editor.templatesShown == 1 }
  }

  @Test
  fun switchingPanesKeepsTheRolesWithoutReadingThemAgain() = runComposeUiTest {
    showScreen()
    onNodeWithTag("settings-pane-general").performClick()
    onNodeWithTag("settings-pane-orchestration").performClick()
    onNodeWithTag("role-edit-review").performScrollTo().assertExists()
    assertEquals(1, editor.reads)
  }

  @Test
  fun showInFinderInTheSheetRevealsTheRolesFile() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-edit-review").performScrollTo().performClick()
    onNodeWithTag("sheet-reveal").assertTextEquals("Show in Finder").performClick()
    awaitUntil { editor.revealed.isNotEmpty() }
    assertEquals(listOf("review"), editor.revealed)
  }

  @Test
  fun aRoleThatCannotBeReadIsShownInTheFinderFromItsRow() = runComposeUiTest {
    editor.roles = editor.roles + ("broken" to null)
    showScreen()
    onNodeWithTag("role-reveal-broken").performScrollTo().assertTextEquals("Show in Finder").performClick()
    awaitUntil { editor.revealed.isNotEmpty() }
    assertEquals(listOf("broken"), editor.revealed)
  }

  @Test
  fun aFinderThatCannotShowTheFileSaysSoUnderTheRoles() = runComposeUiTest {
    editor.revealProblem = "the Finder could not show broken.md"
    editor.roles = editor.roles + ("broken" to null)
    showScreen()
    onNodeWithTag("role-reveal-broken").performScrollTo().performClick()
    awaitUntil { onAllNodesWithTag("role-problem").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("role-problem").assertTextEquals("the Finder could not show broken.md")
  }

  @Test
  fun aTemplateSetOpensOnTheAgentNeutralSetAndListsItsFiles() = runComposeUiTest {
    editor.presence = mapOf("review" to Presence.PRESENT, "orchestrator" to Presence.EMPTY)
    showScreen()
    onNodeWithTag("role-add-set").performScrollTo().performClick()
    awaitUntil { onAllNodesWithTag("template-sheet").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("template-set").assertTextEquals("any-agent")
    onNodeWithText(RoleTemplates.summary("any-agent")).assertExists()
    onNodeWithTag("template-file-implement").assertTextEquals("implement.md: any-agent implement")
    onNodeWithTag("template-file-review").assertTextEquals("review.md: already there, kept")
    onNodeWithTag("template-file-orchestrator").assertTextEquals("orchestrator.md: already there and empty, kept: delete it first to add the template's")
  }

  @Test
  fun theTemplateSheetSaysWhenAddingProjectMdTakesProjectsFromTheUsersOrchestratorMd() = runComposeUiTest {
    fun noteIn(presence: Map<String, Presence>): Boolean {
      editor.presence = presence
      onNodeWithTag("role-add-set").performScrollTo().performClick()
      awaitUntil { onAllNodesWithTag("template-sheet").fetchSemanticsNodes().isNotEmpty() }
      val shown = onAllNodesWithTag("template-project-note").fetchSemanticsNodes().isNotEmpty()
      onNodeWithTag("template-cancel").performClick()
      awaitUntil { onAllNodesWithTag("template-sheet").fetchSemanticsNodes().isEmpty() }
      return shown
    }
    showScreen()
    assertEquals(true, noteIn(mapOf("orchestrator" to Presence.PRESENT)))
    assertEquals(false, noteIn(emptyMap()))
    assertEquals(false, noteIn(mapOf("orchestrator" to Presence.PRESENT, "project" to Presence.PRESENT)))
  }

  @Test
  fun choosingTheOtherSetListsItsFiles() = runComposeUiTest {
    showScreen()
    onNodeWithTag("role-add-set").performScrollTo().performClick()
    awaitUntil { onAllNodesWithTag("template-set").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("template-set").performClick()
    onNodeWithTag("template-set-item-claude-and-codex").performClick()
    awaitUntil { onAllNodesWithText("review.md: claude-and-codex review").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText(RoleTemplates.summary("claude-and-codex")).assertExists()
  }

  @Test
  fun addingASetCopiesItOnceClosesTheSheetAndNamesTheFilesKept() = runComposeUiTest {
    editor.presence = mapOf("review" to Presence.PRESENT, "implement" to Presence.PRESENT)
    showScreen()
    onNodeWithTag("role-add-set").performScrollTo().performClick()
    awaitUntil { onAllNodesWithTag("template-add").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("template-add").performClick()
    awaitUntil { onAllNodesWithTag("template-sheet").fetchSemanticsNodes().isEmpty() }
    assertEquals(listOf("any-agent"), editor.copied)
    awaitUntil { onAllNodesWithTag("role-edit-bugfix").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("role-problem").assertTextEquals("Kept implement.md and review.md, which were already there")
  }

  @Test
  fun aSetWhoseFilesAreAllThereOffersNothingToAdd() = runComposeUiTest {
    editor.presence = RoleTemplates.NAMES.associateWith { Presence.PRESENT }
    showScreen()
    onNodeWithTag("role-add-set").performScrollTo().performClick()
    awaitUntil { onAllNodesWithText("Every file of this set is already in the roles folder.").fetchSemanticsNodes().isNotEmpty() }
    onAllNodesWithTag("template-add").assertCountEquals(0)
    onNodeWithTag("template-cancel").performClick()
    onAllNodesWithTag("template-sheet").assertCountEquals(0)
    assertEquals(emptyList(), editor.copied)
  }
}
