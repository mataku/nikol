package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.scheduler.Schedule
import io.github.mataku.nikol.app.scheduler.ScheduledTask
import io.github.mataku.nikol.app.scheduler.SchedulerModel
import io.github.mataku.nikol.app.scheduler.SchedulerTaskRow
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.Alerts
import io.github.mataku.nikol.ui.core.mac.LocalAlerts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SchedulerPaneTest {
  private val task = ScheduledTask("review", true, "Review the PRs", "~/src", "claude", Schedule.Every(30))
  private val model = SchedulerModel(
    path = "~/.config/nikol/scheduled-tasks.json",
    problems = emptyList(),
    canEdit = true,
    tasks = listOf(SchedulerTaskRow(task, "every 30 min", "10:00", "", failed = false, runs = emptyList())),
    needsYou = false,
  )
  private val commands = ArrayList<Command>()
  private val asked = ArrayList<AlertQuestion>()
  private var answer = true
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    onAnswer(answer)
  }

  private fun show(problem: String? = null, onClose: (() -> Unit)? = null, actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalAlerts provides alerts) {
        SchedulerPane(model, Theme.DEFAULT, { commands += it }, { _, _ -> problem }, { "claude -- <prompt>" }, { "~/work" }, Modifier.width(440.dp), onClose)
      }
    }
    actions()
  }

  @Test
  fun thePaneHasACloseButtonOnlyWhenNoHeaderButtonClosesIt() {
    var closed = 0
    show(onClose = { closed++ }, actions = { onNodeWithTag("scheduler-close").performClick() })
    assertEquals(1, closed)
    show(actions = { onNodeWithTag("scheduler-close").assertDoesNotExist() })
  }

  @Test
  fun aTaskCanBeSwitchedOffAndRunAtOnce() {
    show(actions = {
      onNodeWithTag("scheduler-toggle-review").performClick()
      onNodeWithTag("scheduler-run-review").performClick()
    })
    assertEquals(listOf(Command.SchedulerToggle("review"), Command.SchedulerRunNow("review")), commands)
  }

  @Test
  fun aNewTaskStartsInTheFolderOfTheTabOnScreenAndIsSaved() {
    show(actions = {
      onNodeWithTag("scheduler-add").performClick()
      onNodeWithTag("scheduler-name").performTextInput("triage")
      onNodeWithTag("scheduler-prompt").performTextInput("Triage\nnew issues")
      onNodeWithTag("scheduler-save").performClick()
    })
    assertEquals(listOf<Command>(Command.SchedulerSave(null, TaskForm(name = "triage", prompt = "Triage\nnew issues", folder = "~/work"))), commands)
  }

  @Test
  fun aFormWithAProblemIsNotSavedAndSaysWhy() {
    show(problem = "name is already used", actions = {
      onNodeWithTag("scheduler-add").performClick()
      onNodeWithTag("scheduler-save").performClick()
      onNodeWithText("name is already used").assertIsDisplayed()
    })
    assertEquals(emptyList<Command>(), commands)
  }

  @Test
  fun deletingATaskAsksInAnAlertFirst() {
    show(actions = {
      onNodeWithTag("scheduler-edit-review").performClick()
      onNodeWithTag("scheduler-delete").performClick()
      waitForIdle()
    })
    assertEquals(listOf(true), asked.map { it.destructive })
    assertEquals(listOf<Command>(Command.SchedulerRemove("review")), commands)
  }

  @Test
  fun aDeleteThatIsCancelledKeepsTheTaskAndTheForm() {
    answer = false
    show(actions = {
      onNodeWithTag("scheduler-edit-review").performClick()
      onNodeWithTag("scheduler-delete").performClick()
      waitForIdle()
      onNodeWithTag("scheduler-save").assertIsDisplayed()
    })
    assertEquals(1, asked.size)
    assertEquals(emptyList<Command>(), commands)
  }
}
