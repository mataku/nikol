package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskPlan
import io.github.mataku.nikol.agent.TaskStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimelineTest {
  private val session = "/Users/me/.claude/tasks/00000000-0000-0000-0000-000000000000"
  private val tab = TabId(1)

  private fun task(id: Long, title: String = "Task $id", status: TaskStatus = TaskStatus.PENDING, parent: Long? = null, activity: String? = null) =
    AgentTask(id, title, status, activity, parent = parent)

  private fun plan(vararg tasks: AgentTask) = timelinePlan(tab, "Claude Code", true, TaskPlan(session).read(session, tasks.toList()))!!

  private fun TimelineTask.outline(depth: Int = 0): List<String> =
    listOf("  ".repeat(depth) + "$title $status") + children.flatMap { it.outline(depth + 1) }

  private fun TimelinePlan.outline() = tasks.flatMap { it.outline() }

  @Test
  fun subtasksHangUnderTheirParent() {
    // The plan in the herdr.app timeline screenshot.
    val plan = plan(
      task(1, "Design the local cache", TaskStatus.IN_PROGRESS),
      task(2, "Read the current storage layer", TaskStatus.COMPLETED, parent = 1),
      task(3, "Define the sync queue schema", TaskStatus.IN_PROGRESS, parent = 1, activity = "Comparing a single outbox table with per-entity queues"),
      task(4, "Decide the conflict rule", parent = 1),
      task(5, "Write the sync queue tests"),
      task(6, "Implement the queue and retry"),
      task(7, "Show sync status in the toolbar"),
      task(8, "Run the full test suite"),
    )
    assertEquals(
      listOf(
        "Design the local cache IN_PROGRESS",
        "  Read the current storage layer DONE",
        "  Define the sync queue schema IN_PROGRESS",
        "  Decide the conflict rule PENDING",
        "Write the sync queue tests PENDING",
        "Implement the queue and retry PENDING",
        "Show sync status in the toolbar PENDING",
        "Run the full test suite PENDING",
      ),
      plan.outline(),
    )
    assertEquals(1, plan.done)
    assertEquals(7, plan.total)
    assertEquals(7, plan.percent)
    assertEquals("Comparing a single outbox table with per-entity queues", plan.tasks[0].children[1].note)
    listOf(1.0 / 15, 1.0 / 15, 1.0 / 15, 0.2, 0.2, 0.2, 0.2).zip(plan.leaves).forEach { (share, leaf) -> assertEquals(share, leaf.share, 1e-9) }
  }

  @Test
  fun aParentShowsWhatItsSubtasksAddUpTo() {
    fun parentOf(vararg children: TaskStatus, own: TaskStatus = TaskStatus.PENDING) =
      plan(task(1, status = own), *children.mapIndexed { i, status -> task(i + 2L, status = status, parent = 1) }.toTypedArray()).tasks.single().status

    assertEquals(TimelineStatus.DONE, parentOf(TaskStatus.COMPLETED, TaskStatus.COMPLETED))
    assertEquals(TimelineStatus.IN_PROGRESS, parentOf(TaskStatus.COMPLETED, TaskStatus.PENDING))
    assertEquals(TimelineStatus.PENDING, parentOf(TaskStatus.PENDING, TaskStatus.PENDING))
    assertEquals(TimelineStatus.IN_PROGRESS, parentOf(TaskStatus.PENDING, own = TaskStatus.IN_PROGRESS))
    assertEquals(TimelineStatus.DONE, parentOf(TaskStatus.COMPLETED, own = TaskStatus.PENDING))
  }

  @Test
  fun aSubtaskWaitingOnAnUnfinishedTaskMakesItsParentBlocked() {
    val plan = plan(task(1), AgentTask(2, "Wait", TaskStatus.PENDING, blockedBy = listOf(3), parent = 1), task(3, parent = 1))
    assertEquals(listOf("Task 1 BLOCKED", "  Wait BLOCKED", "  Task 3 PENDING"), plan.outline())
  }

  @Test
  fun aParentThePlanDoesNotShowLeavesTheTaskAtTheTop() {
    assertEquals(listOf("Task 2 PENDING", "Task 3 PENDING"), plan(task(2, parent = 9), task(3)).outline())
  }

  @Test
  fun tasksInALoopStayAtTheTop() {
    assertEquals(listOf("Task 1 PENDING", "  Task 2 PENDING"), plan(task(1, parent = 2), task(2, parent = 1)).outline())
  }

  @Test
  fun subtasksBelowTheDeepestLevelMoveToTheTop() {
    val plan = plan(task(1), task(2, parent = 1), task(3, parent = 2), task(4, parent = 3), task(5, parent = 4))
    assertEquals(
      listOf("Task 1 PENDING", "  Task 2 PENDING", "    Task 3 PENDING", "      Task 4 PENDING", "Task 5 PENDING"),
      plan.outline(),
    )
  }

  @Test
  fun aFinishedPlanIsAtAHundredAndAnUnfinishedOneNever() {
    assertEquals(100, plan(task(1, status = TaskStatus.COMPLETED)).percent)
    val almost = plan(*(1L..200L).map { task(it, status = if (it < 200) TaskStatus.COMPLETED else TaskStatus.PENDING) }.toTypedArray())
    assertEquals(99, almost.percent)
  }

  @Test
  fun aPlanWithNothingShownIsNotInTheTimeline() {
    assertNull(timelinePlan(tab, "Claude Code", true, TaskPlan(session)))
  }
}
