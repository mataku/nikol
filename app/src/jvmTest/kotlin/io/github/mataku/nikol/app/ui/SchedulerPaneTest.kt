package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.scheduler.Schedule
import io.github.mataku.nikol.app.scheduler.ScheduledTask
import io.github.mataku.nikol.app.scheduler.SchedulerModel
import io.github.mataku.nikol.app.scheduler.SchedulerTaskRow
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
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

  private fun show(onClose: (() -> Unit)? = null, actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent { SchedulerPane(model, Theme.DEFAULT, { commands += it }, Modifier.width(440.dp), onClose) }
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
  fun addingAndEditingATaskOpenItsFormInAWindow() {
    show(actions = {
      onNodeWithTag("scheduler-add").performClick()
      onNodeWithTag("scheduler-edit-review").performClick()
    })
    assertEquals(listOf<Command>(Command.OpenTaskForm(), Command.OpenTaskForm("review")), commands)
  }
}
