package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.state.OpenProjectForm
import io.github.mataku.nikol.ui.core.opaque
import java.nio.file.Files
import java.nio.file.Path
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.OpenTaskForm
import io.github.mataku.nikol.app.state.WantedTaskForm
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.Alerts
import io.github.mataku.nikol.ui.core.mac.LocalAlerts
import io.github.mataku.nikol.ui.core.mac.LocalTextFinds
import io.github.mataku.nikol.ui.core.mac.TextFinds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TaskFormScreenTest {
  private val review = TaskForm(name = "review", prompt = "Review the PRs", folder = "~/src")
  private val commands = ArrayList<Command>()
  private val asked = ArrayList<AlertQuestion>()
  private var answer = true
  private val alerts = Alerts { question, onAnswer ->
    asked += question
    onAnswer(answer)
  }
  private var open by mutableStateOf(OpenTaskForm(null))
  private var initial by mutableStateOf(TaskForm(folder = "~/work"))
  private var problem: String? = null
  private var closeRequests by mutableIntStateOf(0)
  private var windowHeight by mutableStateOf(600.dp)

  private fun show(actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalAlerts provides alerts) {
        TaskFormScreen(open, initial, closeRequests, Theme.DEFAULT, { _, _ -> problem }, { "$it -- <prompt>" }, { commands += it })
      }
    }
    actions()
    waitForIdle()
  }

  private fun edit() {
    open = OpenTaskForm("review")
    initial = review
  }

  @Test
  fun aNewTaskStartsInTheFolderOfTheTabOnScreenAndIsSaved() {
    show {
      onNodeWithTag("scheduler-name").assertIsFocused().performTextInput("triage")
      onNodeWithTag("scheduler-prompt").performTextInput("Triage\nnew issues")
      onNodeWithTag("scheduler-save").performClick()
    }
    assertEquals(listOf<Command>(Command.SchedulerSave(null, TaskForm(name = "triage", prompt = "Triage\nnew issues", folder = "~/work"))), commands)
  }

  @Test
  fun aTaskIsChangedUnderItsNameWhichTheFormShowsButDoesNotChange() {
    edit()
    show {
      onNodeWithTag("scheduler-name").assertDoesNotExist()
      onNodeWithText("review").assertIsDisplayed()
      onNodeWithTag("scheduler-prompt").assertIsFocused()
      onNodeWithTag("scheduler-folder").performTextInput("/app")
      onNodeWithTag("scheduler-save").performClick()
    }
    assertEquals(listOf<Command>(Command.SchedulerSave("review", review.copy(folder = "~/src/app"))), commands)
  }

  @Test
  fun aFormWithAProblemIsNotSavedAndSaysWhy() {
    problem = "name is already used"
    show {
      onNodeWithTag("scheduler-save").performClick()
      onNodeWithTag("scheduler-problem").assertTextContains("name is already used")
      onNodeWithTag("scheduler-name").performTextInput("triage")
      onNodeWithTag("scheduler-problem").assertDoesNotExist()
    }
    assertEquals(emptyList(), commands)
  }

  @Test
  fun theFormShowsWhatARunOfTheChosenAgentTypes() = show {
    onNodeWithText("Runs in a tab of the Scheduler workspace as: claude -- <prompt>").assertIsDisplayed()
  }

  @Test
  fun deletingATaskAsksInAnAlertFirst() {
    edit()
    show { onNodeWithTag("scheduler-delete").performClick() }
    assertEquals(listOf(deleteTaskQuestion("review")), asked)
    assertEquals(listOf<Command>(Command.SchedulerRemove("review")), commands)
  }

  @Test
  fun aDeleteThatIsCancelledKeepsTheTaskAndTheForm() {
    answer = false
    edit()
    show {
      onNodeWithTag("scheduler-delete").performClick()
      waitForIdle()
      onNodeWithTag("scheduler-save").assertIsDisplayed()
    }
    assertEquals(1, asked.size)
    assertEquals(emptyList(), commands)
  }

  @Test
  fun aNewTaskCannotBeDeleted() = show { onNodeWithTag("scheduler-delete").assertDoesNotExist() }

  @Test
  fun tabLeavesThePromptForTheNextControl() = show {
    onNodeWithTag("scheduler-prompt").performClick().performTextInput("Triage")
    onNodeWithTag("scheduler-prompt").performKeyInput { pressKey(Key.Tab) }
    onNodeWithTag("scheduler-prompt").assertTextContains("Triage")
    onNodeWithTag("scheduler-name").performKeyInput { pressKey(Key.A) }
    onNodeWithTag("scheduler-prompt").assertTextContains("Triage")
  }

  // The user moves between tabs to look things up while the form is open, and the task file can change under it.
  @Test
  fun whatTheFormWouldOpenWithNowChangesNothingTyped() = show {
    onNodeWithTag("scheduler-name").performTextInput("triage")
    initial = TaskForm(folder = "~/other")
    waitForIdle()
    onNodeWithTag("scheduler-name").assertTextContains("triage")
    onNodeWithTag("scheduler-folder").assertTextContains("~/work")
  }

  @Test
  fun anUntouchedFormClosesWithoutAsking() {
    show { closeRequests++ }
    assertEquals(listOf<Command>(Command.CloseTaskForm), commands)
    assertEquals(emptyList(), asked)
  }

  @Test
  fun aFormWithSomethingTypedAsksBeforeItCloses() {
    answer = false
    show {
      onNodeWithTag("scheduler-name").performTextInput("triage")
      closeRequests++
      waitForIdle()
      assertEquals(listOf<Command>(Command.KeepTaskForm), commands)
      answer = true
      onNodeWithTag("scheduler-cancel").performClick()
    }
    assertEquals(listOf(DISCARD_FORM, DISCARD_FORM), asked)
    assertEquals(listOf(Command.KeepTaskForm, Command.CloseTaskForm), commands)
  }

  @Test
  fun anotherTasksFormTakesOverWithItsOwnValues() {
    show {
      onNodeWithTag("scheduler-name").performTextInput("triage")
      open = open.copy(wanted = WantedTaskForm("review"))
      waitForIdle()
      assertEquals(1, asked.size)
      edit()
      waitForIdle()
      onNodeWithTag("scheduler-prompt").assertTextContains("Review the PRs")
    }
    assertEquals(listOf<Command>(Command.CloseTaskForm), commands)
  }

  @Test
  fun returnInAFieldOfOneLineSavesTheForm() {
    show {
      onNodeWithTag("scheduler-prompt").performTextInput("Triage")
      onNodeWithTag("scheduler-name").performTextInput("triage")
      onNodeWithTag("scheduler-name").performKeyInput { pressKey(Key.Enter) }
    }
    assertEquals(listOf<Command>(Command.SchedulerSave(null, TaskForm(name = "triage", prompt = "Triage", folder = "~/work"))), commands)
  }

  @Test
  fun returnInThePromptIsALineBreakAndCommandReturnSavesTheForm() {
    show {
      onNodeWithTag("scheduler-name").performTextInput("triage")
      onNodeWithTag("scheduler-prompt").performClick().performTextInput("Triage")
      onNodeWithTag("scheduler-prompt").performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(emptyList(), commands)
      onNodeWithTag("scheduler-prompt").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Enter) } }
    }
    assertEquals(listOf<Command>(Command.SchedulerSave(null, TaskForm(name = "triage", prompt = "Triage\n", folder = "~/work"))), commands)
  }

  @Test
  fun escapeAndCommandPeriodCancelAsTheButtonDoes() {
    answer = false
    show {
      onNodeWithTag("scheduler-name").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf<Command>(Command.CloseTaskForm), commands)
      onNodeWithTag("scheduler-name").performTextInput("triage")
      onNodeWithTag("scheduler-prompt").performClick().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Period) } }
    }
    assertEquals(listOf(DISCARD_FORM), asked)
    assertEquals(listOf(Command.CloseTaskForm, Command.KeepTaskForm), commands)
  }

  // The node's own size: its bounds are cut to the part the scrolling form shows.
  private fun ComposeUiTest.promptHeight() = with(density) { onNodeWithTag("scheduler-prompt").fetchSemanticsNode().size.height.toDp() }

  private fun sized(actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent { TaskFormScreen(open, initial, 0, Theme.DEFAULT, { _, _ -> null }, { it }, {}, Modifier.width(560.dp).height(windowHeight)) }
    actions()
  }

  @Test
  fun thePromptTakesTheHeightTheWindowGains() = sized {
    val before = promptHeight()
    windowHeight = 760.dp
    waitForIdle()
    assertEquals(before + 160.dp, promptHeight())
  }

  // A long prompt scrolls in its field, so that the schedule under it stays where it is.
  @Test
  fun aLongPromptScrollsInItsFieldRatherThanGrowingIt() = sized {
    val before = promptHeight()
    val schedule = onNodeWithTag("scheduler-kind").getBoundsInRoot().top
    onNodeWithTag("scheduler-prompt").performTextInput((1..80).joinToString("\n") { "line $it" })
    waitForIdle()
    assertEquals(before, promptHeight())
    assertEquals(schedule, onNodeWithTag("scheduler-kind").getBoundsInRoot().top)
  }

  @Test
  fun inAWindowTooLowThePromptKeepsAFewLinesAndTheFormScrolls() = sized {
    windowHeight = 300.dp
    waitForIdle()
    assertTrue(promptHeight() >= 100.dp, "the prompt is ${promptHeight()} high")
  }

  // As the form's window does with the Find commands of the menu and of their keys.
  @Test
  fun theWindowsFindCommandsSearchThePromptAndNothingElse() {
    val finds = TextFinds()
    edit()
    runComposeUiTest {
      setContent {
        CompositionLocalProvider(LocalTextFinds provides finds) { TaskFormScreen(open, initial, 0, Theme.DEFAULT, { _, _ -> null }, { it }, { commands += it }) }
      }
      waitForIdle()
      runOnIdle {
        assertTrue(finds.take(Command.OpenFind))
        assertFalse(finds.take(Command.Copy))
      }
      waitForIdle()
      onNodeWithTag("scheduler-prompt-find-field").assertIsFocused().performTextInput("the")
      waitForIdle()
      onNodeWithTag("scheduler-prompt-find-count").assertTextContains("1 / 1")
      runOnIdle { assertTrue(finds.take(Command.FindNext) && finds.take(Command.FindPrevious)) }
      onNodeWithTag("scheduler-folder").performClick()
      runOnIdle { assertTrue(finds.take(Command.OpenFind)) }
      waitForIdle()
      onNodeWithTag("scheduler-folder").assertIsFocused()
    }
    assertEquals(emptyList(), commands)
  }

  @Test
  fun drawsTheFormsBesideTheProjectsForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val daily = review.copy(daily = true, hour = 9, minute = 30, days = setOf(1, 2, 3, 4, 5))
    for ((name, theme) in listOf("task-form" to Theme.DEFAULT, "task-form-light" to Theme.LIGHT)) {
      val shot = ImageComposeScene(1680, 600, Density(1f)) {
        Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
          ProjectFormScreen(OpenProjectForm(null), ProjectForm(repositories = "~/src/app"), 0, theme, {}, Modifier.width(560.dp).fillMaxHeight())
          TaskFormScreen(OpenTaskForm(null), TaskForm(folder = "~/work"), 0, theme, { _, _ -> null }, { "$it -- <prompt>" }, {}, Modifier.width(560.dp).fillMaxHeight())
          TaskFormScreen(OpenTaskForm("review"), daily, 0, theme, { _, _ -> null }, { "$it -- <prompt>" }, {}, Modifier.width(560.dp).fillMaxHeight())
        }
      }
      try {
        Files.write(Path.of(directory, "$name.png"), shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }

  @Test
  fun drawsTheFindBarOverThePromptForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val finds = TextFinds()
    val long = review.copy(prompt = (1..40).joinToString("\n") { "Review the pull requests of repository $it." })
    val shot = ImageComposeScene(560, 640, Density(1f)) {
      CompositionLocalProvider(LocalTextFinds provides finds) {
        Box(Modifier.fillMaxSize().background(Color(opaque(Theme.DEFAULT.background)))) {
          TaskFormScreen(OpenTaskForm("review"), long, 0, Theme.DEFAULT, { _, _ -> null }, { "$it -- <prompt>" }, {}, Modifier.fillMaxSize())
        }
      }
    }
    try {
      shot.render(0)
      finds.open()
      shot.render(16_000_000)
      Files.write(Path.of(directory, "task-form-find.png"), shot.render(32_000_000).encodeToData()!!.bytes)
    } finally {
      shot.close()
    }
  }
}
