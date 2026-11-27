package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskPlan
import io.github.mataku.nikol.agent.TaskStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimelineLayoutTest {
  private val session = "/Users/me/.claude/tasks/00000000-0000-0000-0000-000000000000"

  private fun task(id: Long, status: TaskStatus = TaskStatus.PENDING, parent: Long? = null) = AgentTask(id, "Task $id", status, parent = parent)

  private fun plan(vararg tasks: AgentTask, tab: TabId = TabId(1), focused: Boolean = true) =
    timelinePlan(tab, "Claude Code", focused, TaskPlan(session).read(session, tasks.toList()))!!

  // The plan in the herdr.app timeline screenshot.
  private val screenshot = plan(
    task(1, TaskStatus.IN_PROGRESS),
    task(2, TaskStatus.COMPLETED, parent = 1),
    task(3, TaskStatus.IN_PROGRESS, parent = 1),
    task(4, parent = 1),
    task(5),
    task(6),
    task(7),
    task(8),
  )

  @Test
  fun theFocusedTabsPlanIsShown() {
    val other = plan(task(1), tab = TabId(1), focused = false)
    val focused = plan(task(1), tab = TabId(2), focused = true)
    assertEquals(focused, shownPlan(listOf(other, focused)))
  }

  @Test
  fun withoutAPlanInTheFocusedTabTheFirstPlanIsShown() {
    val first = plan(task(1), tab = TabId(1), focused = false)
    val second = plan(task(1), tab = TabId(2), focused = false)
    assertEquals(first, shownPlan(listOf(first, second)))
  }

  @Test
  fun aPlanWithoutAnAgentRecordIsNamedLikeItsTab() {
    val tasks = TaskPlan(session).read(session, listOf(task(1)))
    val state = AppState(
      terminals = mapOf(TerminalId(1) to TerminalInfo(title = "✳ Topic", process = "claude", tasks = tasks)),
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
      activeWorkspace = WorkspaceId(1),
    )
    assertEquals("claude", state.timeline.single().name)
  }

  @Test
  fun noPlansShowNothing() {
    assertNull(shownPlan(emptyList()))
  }

  @Test
  fun rowsFollowTheTreeDepthFirst() {
    val rows = timelineRows(screenshot)
    assertEquals(listOf(1L, 2, 3, 4, 5, 6, 7, 8), rows.map { it.task.id })
    assertEquals(listOf(0, 1, 1, 1, 0, 0, 0, 0), rows.map { it.depth })
  }

  @Test
  fun aRowKnowsWhetherTheRailGoesOnBelowIt() {
    val rows = timelineRows(screenshot)
    assertEquals(listOf(true, true, false, false, false, false, false, false), rows.map { it.first })
    assertEquals(listOf(false, false, false, true, false, false, false, true), rows.map { it.last })
    // The top-level rail goes on past the subtasks of task 1 to task 5.
    assertEquals(listOf(true), rows[1].rails)
    assertEquals(listOf(true), rows[3].rails)
    assertEquals(emptyList(), rows[7].rails)
  }

  @Test
  fun railsReachDownToTheDeepestLevel() {
    val deep = plan(task(1), task(2, parent = 1), task(3, parent = 2), task(4, parent = 3), task(5, parent = 1))
    val rows = timelineRows(deep)
    assertEquals(listOf(0, 1, 2, 3, 1), rows.map { it.depth })
    assertEquals(listOf(false, true, false), rows[3].rails)
    assertEquals(listOf(false), rows[4].rails)
  }

  @Test
  fun theBarHasOneSegmentPerLeafSizedByItsShare() {
    val segments = progressSegments(screenshot)
    assertEquals(
      listOf(
        TimelineStatus.DONE, TimelineStatus.IN_PROGRESS, TimelineStatus.PENDING,
        TimelineStatus.PENDING, TimelineStatus.PENDING, TimelineStatus.PENDING, TimelineStatus.PENDING,
      ),
      segments.map { it.status },
    )
    listOf(1.0 / 15, 1.0 / 15, 1.0 / 15, 0.2, 0.2, 0.2, 0.2).zip(segments).forEach { (share, segment) -> assertEquals(share, segment.share, 1e-9) }
    assertEquals(1.0, segments.sumOf { it.share }, 1e-9)
  }
}
