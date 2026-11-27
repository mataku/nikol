package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskStatus
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSession
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskWatchTest {
  private val session = "00000000-0000-0000-0000-000000000000"
  private val list = "/Users/me/.claude/tasks/$session"
  private val claude = Foreground(200, "2.1.332", isShell = false)
  private val shell = Foreground(100, "zsh", isShell = true)

  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private val store = AppStore(host, FakeClipboard()) { posted += it }
  private val state get() = store.state.value
  private val files = HashMap<String, List<AgentTask>>()
  private val sessions = AgentSessions { app, group -> if (app == AgentApp.CLAUDE_CODE && group == 200) AgentSession("/Users/me/project", session, list) else null }
  private val sent = ArrayList<Command>()
  private val watch = TaskWatch({ state }, host::probe, sessions, { files[it].orEmpty() }) { sent += it; store.run(it) }

  private fun startClaude(): TerminalId {
    store.run(Command.CreateWorkspace())
    val id = state.active!!
    host.listeners.getValue(id)(TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    host.listeners.getValue(id)(TerminalEvent.ForegroundChanged("2.1.332", isShell = false))
    posted.toList().also { posted.clear() }.forEach { it() }
    host.probes[id] = TerminalProbe("/Users/me/project", claude)
    return id
  }

  private fun task(id: Long, status: TaskStatus = TaskStatus.PENDING, activity: String? = null) = AgentTask(id, "Task $id", status, activity)

  @Test
  fun theTasksOfAClaudeSessionReachTheTimeline() {
    val id = startClaude()
    files[list] = listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.IN_PROGRESS, "Doing task 2"), task(3))
    watch.check()
    val plan = state.timeline.single()
    assertEquals(state.workspaces.single().tabs.single().id, plan.tab)
    assertEquals("Claude Code", plan.name)
    assertTrue(plan.focused)
    assertEquals(1, plan.done)
    assertEquals(3, plan.total)
    assertEquals(33, plan.percent)
    assertEquals(
      listOf(
        TimelineTask(1, "Task 1", TimelineStatus.DONE, null, 1.0 / 3),
        TimelineTask(2, "Task 2", TimelineStatus.IN_PROGRESS, "Doing task 2", 1.0 / 3),
        TimelineTask(3, "Task 3", TimelineStatus.PENDING, null, 1.0 / 3),
      ),
      plan.tasks,
    )
    assertEquals(list, state.terminals.getValue(id).tasks?.list)
  }

  @Test
  fun thePlanIsNamedLikeTheAgentInTheSidebar() {
    val id = startClaude()
    host.listeners.getValue(id)(TerminalEvent.TitleChanged("✳ Add offline sync to notes"))
    posted.toList().also { posted.clear() }.forEach { it() }
    files[list] = listOf(task(1))
    watch.check()
    assertEquals("Add offline sync to notes", state.timeline.single().name)
  }

  @Test
  fun anUnchangedListIsNotSentAgain() {
    startClaude()
    files[list] = listOf(task(1))
    watch.check()
    watch.check()
    assertEquals(1, sent.size)
    files[list] = listOf(task(1, TaskStatus.COMPLETED))
    watch.check()
    assertEquals(2, sent.size)
  }

  @Test
  fun aSessionWithoutTasksShowsNoPlan() {
    startClaude()
    watch.check()
    assertEquals(emptyList(), state.timeline)
  }

  @Test
  fun thePlanGoesWhenClaudeLeavesTheForeground() {
    val id = startClaude()
    files[list] = listOf(task(1))
    watch.check()
    host.probes[id] = TerminalProbe("/Users/me/project", shell)
    watch.check()
    assertNull(state.terminals.getValue(id).tasks)
    assertEquals(emptyList(), state.timeline)
  }

  @Test
  fun aTerminalThatNeverRanClaudeSendsNothing() {
    store.run(Command.CreateWorkspace())
    host.probes[state.active!!] = TerminalProbe("/Users/me", shell)
    watch.check()
    assertEquals(emptyList(), sent)
  }

  @Test
  fun onlyTheWorkspaceOnScreenIsInTheTimeline() {
    startClaude()
    files[list] = listOf(task(1))
    watch.check()
    store.run(Command.CreateWorkspace())
    assertEquals(emptyList(), state.timeline)
    store.run(Command.PreviousWorkspace)
    assertEquals(1, state.timeline.size)
  }
}
