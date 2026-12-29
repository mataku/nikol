package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.scheduler.FireOutcome
import io.github.mataku.nikol.app.scheduler.SCHEDULER_NAME
import io.github.mataku.nikol.app.scheduler.SCHEDULER_SIDE
import io.github.mataku.nikol.app.scheduler.SchedulerFiles
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.app.scheduler.taskFormProblem
import io.github.mataku.nikol.app.scheduler.taskFormStart
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.SchedulerSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreSchedulerTest {
  private class Files : SchedulerFiles {
    val launches = ArrayList<Triple<String, String, String>>()
    val saved = ArrayList<String>()
    var writes = true
    override val home = "/Users/me"

    override fun runFolder(task: String) = "/support/scheduler/$task"

    override fun writeLaunch(task: String, prompt: String, script: String): String? {
      launches += Triple(task, prompt, script)
      return if (writes) "/support/scheduler/$task/start.sh" else null
    }

    override fun save(text: String) {
      saved += text
    }
  }

  private val host = FakeHost()
  private val files = Files()
  private val layouts = FakeLayoutSaver()
  private val posted = ArrayList<() -> Unit>()
  private var wall = 1_000L
  private var settings = Settings()
  private val store by lazy {
    AppStore(host, FakeClipboard(), LoadedSettings(settings, SettingsLoad.OK), layoutSaver = layouts, wallClock = { wall }, schedulerFiles = files) { posted += it }
  }
  private val state get() = store.state.value

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun report(state: State) = TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""))

  private fun withTask(form: TaskForm = TaskForm(name = "review", prompt = "Review\nthe PRs", folder = "~/src", every = 15)) {
    store.run(Command.CreateWorkspace())
    store.run(Command.SchedulerFileRead(null))
    store.run(Command.SchedulerSave(null, form))
  }

  private fun runs() = state.scheduler.runs

  private fun schedulerWorkspace() = state.workspaces.single { it.id == state.scheduler.workspace }

  @Test
  fun aSavedTaskIsWrittenToTheFileAndKeptInTheState() {
    withTask()
    assertEquals(listOf("review"), state.scheduler.file.tasks.map { it.name })
    assertContains(files.saved.single(), "\"name\": \"review\"")
  }

  @Test
  fun aReadOfItsOwnEarlierSaveDoesNotBringBackTheTasksBeforeALaterOne() {
    withTask()
    store.run(Command.SchedulerToggle("review"))
    store.run(Command.SchedulerFileRead(files.saved[0]))
    assertFalse(state.scheduler.file.tasks.single().enabled)
    store.run(Command.SchedulerFileRead(files.saved[1]))
    store.run(Command.SchedulerFileRead(files.saved[0]))
    assertTrue(state.scheduler.file.tasks.single().enabled)
  }

  @Test
  fun aFileThatCouldNotBeReadIsNeverWrittenOver() {
    store.run(Command.CreateWorkspace())
    store.run(Command.SchedulerFileRead(null, failure = "unreadable"))
    store.run(Command.SchedulerSave(null, TaskForm(name = "a", prompt = "p", folder = "~")))
    store.run(Command.SchedulerFileRead("{ not json"))
    store.run(Command.SchedulerSave(null, TaskForm(name = "a", prompt = "p", folder = "~")))
    assertEquals(emptyList(), files.saved)
  }

  @Test
  fun aFireOpensTheRunInTheSchedulersWorkspaceWithoutShowingIt() {
    withTask()
    val shown = state.activeWorkspace
    store.run(Command.SchedulerFire(listOf("review")))
    val run = runs().single()
    assertEquals(shown, state.activeWorkspace)
    assertEquals(SCHEDULER_NAME, schedulerWorkspace().name)
    assertEquals(listOf(run.terminal), schedulerWorkspace().tabs.map { it.terminal })
    assertEquals(" sh '/support/scheduler/review/start.sh'\r", host.inputs[run.terminal])
    assertEquals("/Users/me/src", host.directories[run.terminal])
    val (task, prompt, script) = files.launches.single()
    assertEquals("review" to "Review\nthe PRs", task to prompt)
    assertContains(script, "cd '/Users/me/src' || exit 1")
    assertContains(script, "export CLAUDE_CODE_SKIP_PROMPT_HISTORY='1'")
    assertContains(script, "exec 'claude' '--' \"$(cat '/support/scheduler/review/prompt.md')\"")
    assertEquals(FireOutcome.STARTED, state.scheduler.fired.getValue("review").outcome)
  }

  @Test
  fun theHistorySwitchLetsTheAgentKeepItsSession() {
    settings = Settings(scheduler = SchedulerSettings(saveHistory = true))
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    assertFalse("CLAUDE_CODE_SKIP_PROMPT_HISTORY" in files.launches.single().third)
  }

  @Test
  fun aDisabledTaskDoesNotFireOnTheClockButRunsByHand() {
    withTask()
    store.run(Command.SchedulerToggle("review"))
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(emptyList(), runs())
    store.run(Command.SchedulerRunNow("review"))
    assertEquals(1, runs().size)
  }

  @Test
  fun aRunThatStopsBringsTheSchedulerWorkspaceToTheTopOfTheRecentOrder() {
    settings = Settings(workspaceOrder = WorkspaceOrder.RECENT)
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val first = runs().single().terminal
    send(first, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(first, report(State.WORKING))
    assertEquals(schedulerWorkspace(), state.orderedWorkspaces().last())
    send(first, report(State.DONE))
    assertEquals(schedulerWorkspace(), state.orderedWorkspaces().first())
  }

  @Test
  fun aRunThatStillWorksIsLeftAndTheFireSkipped() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val first = runs().single().terminal
    send(first, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(first, report(State.WORKING))
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(1, runs().size)
    assertEquals(FireOutcome.SKIPPED, state.scheduler.fired.getValue("review").outcome)
    assertEquals("working", state.scheduler.fired.getValue("review").detail)
  }

  @Test
  fun aRunThatStoppedIsEndedAndANewOneStarted() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val first = runs().single().terminal
    send(first, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(first, report(State.DONE))
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(listOf(first), host.endedForegrounds)
    assertEquals(2, runs().size)
    assertEquals(2, schedulerWorkspace().tabs.size)
  }

  @Test
  fun aStoppedRunOnScreenIsLeftForTheUserAndTheFireSkipped() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val first = runs().single().terminal
    send(first, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(first, report(State.IDLE))
    store.run(Command.SelectWorkspace(state.scheduler.workspace!!))
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(emptyList(), host.endedForegrounds)
    assertEquals(1, runs().size)
    assertEquals("open on screen", state.scheduler.fired.getValue("review").detail)
  }

  @Test
  fun aRunEndsWhenTheShellComesBackAndOnlyFiveEndedAreKept() {
    withTask()
    val terminals = (1..7).map {
      wall = it * 1_000L
      store.run(Command.SchedulerFire(listOf("review")))
      val run = runs().last().terminal
      send(run, TerminalEvent.ForegroundChanged("claude", isShell = false))
      send(run, TerminalEvent.ForegroundChanged("fish", isShell = true))
      run
    }
    assertEquals(7_000L, runs().last().endedAt)
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(terminals.take(2), host.closed)
    assertTrue(terminals.drop(2).all { it in schedulerWorkspace().tabs.map { tab -> tab.terminal } })
  }

  @Test
  fun aRunWhoseTabClosesLeavesTheList() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val run = runs().single().terminal
    send(run, TerminalEvent.Exited(0))
    assertEquals(emptyList(), runs())
  }

  @Test
  fun aRunThatNeverStartedEndsAtTheNextFire() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val first = runs().single().terminal
    wall += 15 * 60_000
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(wall, runs().first { it.terminal == first }.endedAt)
    assertEquals(2, runs().size)
    assertEquals(emptyList(), host.endedForegrounds)
  }

  @Test
  fun aTaskRemovedByHandTakesItsLastOutcomeWithIt() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    store.run(Command.SchedulerFileRead("""{ "tasks": [] }"""))
    assertNull(state.scheduler.fired["review"])
  }

  @Test
  fun aStartScriptThatCannotBeWrittenFailsTheFire() {
    files.writes = false
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    assertEquals(emptyList(), runs())
    assertEquals(FireOutcome.FAILED, state.scheduler.fired.getValue("review").outcome)
  }

  @Test
  fun removingATaskClosesItsRuns() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val run = runs().single().terminal
    store.run(Command.SchedulerRemove("review"))
    assertEquals(emptyList(), state.scheduler.file.tasks)
    assertEquals(listOf(run), host.closed)
    assertNull(state.scheduler.fired["review"])
  }

  @Test
  fun theSchedulersWorkspaceIsNotSavedAndItsRunsEndEvenWhenProgramsAreKept() {
    settings = Settings(keepProgramsOnQuit = true)
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val run = runs().single().terminal
    store.run(Command.Quit)
    val saved: SavedLayout = layouts.saved.last()
    assertEquals(1, saved.workspaces.size)
    assertEquals(listOf(run), host.closed)
    assertTrue(host.keptOnQuit)
  }

  @Test
  fun closingTheLastWorkspaceOfTheUsersQuitsEvenWithTheSchedulersOpen() {
    withTask()
    store.run(Command.SchedulerFire(listOf("review")))
    val mine = state.workspaces.first { it.id != state.scheduler.workspace }
    store.run(Command.CloseWorkspace(mine.id))
    assertTrue(state.quitting)
  }

  @Test
  fun theSidePaneTakesThePlaceOfASideLens() {
    store.run(Command.CreateWorkspace())
    store.run(Command.ToggleSide("inbox"))
    store.run(Command.ToggleScheduler)
    assertEquals(SCHEDULER_SIDE, state.sideLens)
    store.run(Command.ToggleScheduler)
    assertNull(state.sideLens)
  }

  @Test
  fun aNewTasksFormStartsWithTheFolderOnScreenUnderTheHomeFolder() {
    store.run(Command.CreateWorkspace())
    store.run(Command.SchedulerFileRead(null))
    host.probes[state.active!!] = TerminalProbe("/Users/me/src/app", null, null)
    store.run(Command.OpenTaskForm())
    assertEquals(TaskForm(folder = "~/src/app"), state.taskFormStart(state.overlays.taskForm!!))
    assertNull(state.scheduler.taskFormProblem(null, TaskForm(name = "triage", prompt = "p", folder = "~/src/app")))
  }

  @Test
  fun aTasksFormStartsWithTheTasksOwnValues() {
    withTask()
    store.run(Command.OpenTaskForm("review"))
    assertEquals(TaskForm(name = "review", prompt = "Review\nthe PRs", folder = "~/src", every = 15), state.taskFormStart(state.overlays.taskForm!!))
  }

  @Test
  fun noFormOpensForATaskThatIsNotThereOrAFileThatCannotBeChanged() {
    withTask()
    store.run(Command.OpenTaskForm("gone"))
    assertNull(state.overlays.taskForm)
    store.run(Command.SchedulerFileRead("{ not json"))
    store.run(Command.OpenTaskForm())
    assertNull(state.overlays.taskForm)
  }

  @Test
  fun anotherTasksFormWaitsUntilTheOpenOneLetsGo() {
    withTask()
    store.run(Command.OpenTaskForm())
    store.run(Command.OpenTaskForm("review"))
    assertEquals(OpenTaskForm(null, wanted = WantedTaskForm("review")), state.overlays.taskForm)
    store.run(Command.KeepTaskForm)
    assertEquals(OpenTaskForm(null), state.overlays.taskForm)
    store.run(Command.OpenTaskForm("review"))
    store.run(Command.CloseTaskForm)
    assertEquals(OpenTaskForm("review"), state.overlays.taskForm)
    store.run(Command.OpenTaskForm("review"))
    assertEquals(OpenTaskForm("review"), state.overlays.taskForm)
    store.run(Command.CloseTaskForm)
    assertNull(state.overlays.taskForm)
  }

  @Test
  fun aSavedFormCloses() {
    withTask()
    store.run(Command.OpenTaskForm("review"))
    store.run(Command.SchedulerSave("review", TaskForm(name = "review", prompt = "Review all", folder = "~/src", every = 15)))
    assertNull(state.overlays.taskForm)
    assertEquals("Review all", state.scheduler.file.tasks.single().prompt)
  }

  // Closed, the form would take what was typed with it while nothing was written.
  @Test
  fun aFormStaysOpenAndSaysWhyWhenTheFileCanNoLongerBeChanged() {
    withTask()
    store.run(Command.OpenTaskForm())
    store.run(Command.SchedulerFileRead("{ not json"))
    val form = TaskForm(name = "triage", prompt = "p", folder = "~")
    assertEquals("scheduled-tasks.json is not valid JSON", state.scheduler.taskFormProblem(null, form))
    store.run(Command.SchedulerSave(null, form))
    assertEquals(OpenTaskForm(null), state.overlays.taskForm)
    assertEquals(1, files.saved.size)
  }

  // Added again, it would run at its next time as a task switched on, though the user took it out of the file.
  @Test
  fun aTaskTakenOutOfTheFileUnderItsOpenFormIsNotAddedAgain() {
    withTask()
    store.run(Command.OpenTaskForm("review"))
    store.run(Command.SchedulerFileRead("{ \"tasks\": [] }"))
    val form = TaskForm(name = "review", prompt = "Review all", folder = "~/src")
    assertEquals("review is no longer a task in scheduled-tasks.json", state.scheduler.taskFormProblem("review", form))
    store.run(Command.SchedulerSave("review", form))
    assertEquals(emptyList(), state.scheduler.file.tasks)
    assertEquals(OpenTaskForm("review"), state.overlays.taskForm)
    assertEquals(1, files.saved.size)
  }

  @Test
  fun aFormSaysWhatItsTaskLacks() {
    withTask()
    assertEquals("name is already used", state.scheduler.taskFormProblem(null, TaskForm(name = "review", prompt = "p", folder = "~")))
    assertNull(state.scheduler.taskFormProblem("review", TaskForm(name = "review", prompt = "p", folder = "~")))
  }

  @Test
  fun deletingTheTaskOfTheOpenFormClosesIt() {
    withTask()
    store.run(Command.OpenTaskForm("review"))
    store.run(Command.SchedulerRemove("review"))
    assertNull(state.overlays.taskForm)
    assertEquals(emptyList(), state.scheduler.file.tasks)
  }

  // The pane lists why a save failed, but the form's window stays in use with the pane closed.
  @Test
  fun aSaveThatFailedIsSaidInANoticeWhileThePaneIsClosed() {
    withTask()
    store.run(Command.SchedulerSaveFailed("Could not save scheduled-tasks.json: disk full"))
    assertEquals(listOf(SCHEDULER_NAME to "Could not save scheduled-tasks.json: disk full"), state.lensNotices.map { it.lens to it.text })
    store.run(Command.ToggleScheduler)
    store.run(Command.SchedulerSaveFailed("Could not save scheduled-tasks.json: disk full"))
    assertEquals(1, state.lensNotices.size)
    assertEquals("Could not save scheduled-tasks.json: disk full", state.scheduler.saveFailure)
  }
}
