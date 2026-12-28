package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.OpenProjectForm
import io.github.mataku.nikol.app.state.WantedProjectForm
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.Alerts
import io.github.mataku.nikol.ui.core.mac.LocalAlerts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProjectFormScreenTest {
  private val id = ProjectId("a".repeat(32))
  private val commands = ArrayList<Command>()
  private val asked = ArrayList<AlertQuestion>()
  private var discards = true
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    onAnswer(discards)
  }
  private var open by mutableStateOf(OpenProjectForm(null))
  private var initial by mutableStateOf(ProjectForm(repositories = "~/src/app"))
  private var closeRequests by mutableIntStateOf(0)

  private fun show(actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent { CompositionLocalProvider(LocalAlerts provides alerts) { ProjectFormScreen(open, initial, closeRequests, Theme.DEFAULT, { commands += it }) } }
    actions()
    waitForIdle()
  }

  @Test
  fun aNewProjectIsTypedAndCreated() {
    show {
      onNodeWithTag("project-title").assertIsFocused().performTextInput("Ruby 4.1")
      onNodeWithTag("project-instructions").performTextInput("One gem at a time.")
      onNodeWithTag("project-save").performClick()
    }
    assertEquals(listOf<Command>(Command.CreateProject(ProjectForm("Ruby 4.1", "", "One gem at a time.", "~/src/app"))), commands)
  }

  @Test
  fun returnInTheTitleCreatesTheProjectAndInTheInstructionsItIsALineBreak() {
    show {
      onNodeWithTag("project-instructions").performTextInput("One gem")
      onNodeWithTag("project-instructions").performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(emptyList(), commands)
      onNodeWithTag("project-title").performTextInput("Ruby 4.1")
      onNodeWithTag("project-title").performKeyInput { pressKey(Key.Enter) }
    }
    assertEquals(listOf<Command>(Command.CreateProject(ProjectForm("Ruby 4.1", "", "One gem\n", "~/src/app"))), commands)
  }

  @Test
  fun escapeClosesTheForm() {
    show { onNodeWithTag("project-title").performKeyInput { pressKey(Key.Escape) } }
    assertEquals(listOf<Command>(Command.CloseProjectForm), commands)
  }

  @Test
  fun whatIsMissingIsSaidAndNothingRuns() {
    show {
      onNodeWithTag("project-save").performClick()
      onNodeWithTag("project-problem").assertTextContains("Give the project a title")
    }
    assertEquals(emptyList(), commands)
  }

  @Test
  fun aProjectIsEditedUnderItsId() {
    open = OpenProjectForm(id)
    initial = ProjectForm("Ruby 4.1", repositories = "/src/app")
    show {
      onNodeWithTag("project-description").performTextInput("Upgrade")
      onNodeWithTag("project-save").performClick()
    }
    assertEquals(listOf<Command>(Command.EditProject(id, initial.copy(description = "Upgrade"))), commands)
  }

  @Test
  fun whyItCouldNotBeSavedShows() {
    open = OpenProjectForm(null, "Nikol could not save Ruby")
    show { onNodeWithTag("project-problem").assertTextContains("Nikol could not save Ruby") }
  }

  @Test
  fun whyItCouldNotBeSavedGoesOnceTheFormChanges() {
    open = OpenProjectForm(null, "Nikol could not save Ruby")
    show {
      onNodeWithTag("project-title").performTextInput("Ruby")
      onNodeWithTag("project-problem").assertDoesNotExist()
      onNodeWithTag("project-save").performClick()
      onNodeWithTag("project-problem").assertTextContains("Nikol could not save Ruby")
    }
  }

  @Test
  fun tabMovesBetweenTheFieldsOfSeveralLines() = show {
    onNodeWithTag("project-repositories").performClick().performKeyInput { pressKey(Key.Tab) }
    onNodeWithTag("project-instructions").assertIsFocused().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    onNodeWithTag("project-repositories").assertIsFocused().assertTextContains("~/src/app")
  }

  // The user moves between tabs to look things up while the form is open.
  @Test
  fun anotherTabComingOnScreenChangesNothingTyped() = show {
    onNodeWithTag("project-title").performTextInput("Ruby")
    initial = ProjectForm(repositories = "~/src/other")
    waitForIdle()
    onNodeWithTag("project-title").assertTextContains("Ruby")
    onNodeWithTag("project-repositories").assertTextContains("~/src/app")
  }

  @Test
  fun anUntouchedFormClosesWithoutAsking() {
    show { closeRequests++ }
    assertEquals(listOf<Command>(Command.CloseProjectForm), commands)
    assertEquals(emptyList(), asked)
  }

  @Test
  fun aFormWithSomethingTypedAsksBeforeItCloses() {
    discards = false
    show {
      onNodeWithTag("project-title").performTextInput("Ruby")
      closeRequests++
      waitForIdle()
      assertEquals(listOf<Command>(Command.KeepProjectForm), commands)
      discards = true
      onNodeWithTag("project-cancel").performClick()
    }
    assertEquals(listOf(DISCARD_FORM, DISCARD_FORM), asked)
    assertEquals(listOf(Command.KeepProjectForm, Command.CloseProjectForm), commands)
  }

  @Test
  fun anotherProjectsFormTakesOverWithItsOwnValues() {
    show {
      onNodeWithTag("project-title").performTextInput("Ruby")
      open = open.copy(wanted = WantedProjectForm(id))
      waitForIdle()
      assertEquals(1, asked.size)
      open = OpenProjectForm(id)
      initial = ProjectForm("Auth", repositories = "/src/auth")
      waitForIdle()
      onNodeWithTag("project-title").assertTextContains("Auth")
    }
    assertEquals(listOf<Command>(Command.CloseProjectForm), commands)
  }
}
