package io.github.mataku.nikol.agent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TaskPlanTest {
  private val session = "/Users/me/.claude/tasks/00000000-0000-0000-0000-000000000000"
  private val other = "/Users/me/.claude/tasks/00000000-0000-0000-0000-000000000001"

  private fun task(id: Long, status: TaskStatus = TaskStatus.PENDING, blockedBy: List<Long> = emptyList()) =
    AgentTask(id, "Task $id", status, blockedBy = blockedBy)

  private fun TaskPlan.ids() = shown.map { it.id }

  @Test
  fun tasksAreShownInTheOrderTheyWereCreated() {
    val plan = TaskPlan(session).read(session, listOf(task(10), task(2), task(1)))
    assertEquals(listOf(1L, 2L, 10L), plan.ids())
  }

  @Test
  fun aPlanSeenFinishedLeavesWhenANewTaskIsCreated() {
    // The order seen while probing: two tasks finished, then a second plan in the same session.
    val finished = TaskPlan(session)
      .read(session, listOf(task(1), task(2)))
      .read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.COMPLETED)))
    assertTrue(finished.isFinished)
    assertEquals(listOf(1L, 2L), finished.ids())
    val next = finished.read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.COMPLETED), task(3), task(4)))
    assertEquals(listOf(3L, 4L), next.ids())
    assertEquals(listOf(3L, 4L), next.read(session, next.tasks).ids())
  }

  @Test
  fun tasksFinishedWithinAPlanStay() {
    val plan = TaskPlan(session)
      .read(session, listOf(task(1), task(2), task(3)))
      .read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.COMPLETED), task(3, TaskStatus.IN_PROGRESS)))
    assertEquals(listOf(1L, 2L, 3L), plan.ids())
  }

  @Test
  fun aTaskAddedBeforeThePlanFinishedJoinsIt() {
    val plan = TaskPlan(session)
      .read(session, listOf(task(1, TaskStatus.COMPLETED), task(2)))
      .read(session, listOf(task(1, TaskStatus.COMPLETED), task(2), task(3)))
      .read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.COMPLETED), task(3, TaskStatus.COMPLETED)))
    assertEquals(listOf(1L, 2L, 3L), plan.ids())
  }

  @Test
  fun aSessionFirstReadWithBothPlansShowsBoth() {
    val plan = TaskPlan(session).read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, TaskStatus.COMPLETED), task(3)))
    assertEquals(listOf(1L, 2L, 3L), plan.ids())
  }

  @Test
  fun aDeletedTaskGoes() {
    val plan = TaskPlan(session).read(session, listOf(task(3), task(4))).read(session, listOf(task(3)))
    assertEquals(listOf(3L), plan.ids())
  }

  @Test
  fun anotherSessionStartsOver() {
    val finished = TaskPlan(session).read(session, listOf(task(1, TaskStatus.COMPLETED)))
    val next = finished.read(other, listOf(task(1), task(2)))
    assertEquals(other, next.list)
    assertEquals(listOf(1L, 2L), next.ids())
  }

  @Test
  fun aTaskIsBlockedWhileATaskItWaitsOnIsUnfinished() {
    val plan = TaskPlan(session).read(session, listOf(task(1, TaskStatus.IN_PROGRESS), task(2, blockedBy = listOf(1)), task(3, blockedBy = listOf(9))))
    assertTrue(plan.isBlocked(plan.tasks[1]))
    assertFalse(plan.isBlocked(plan.tasks[2]))
    val done = plan.read(session, listOf(task(1, TaskStatus.COMPLETED), task(2, blockedBy = listOf(1))))
    assertFalse(done.isBlocked(done.tasks[1]))
  }

  @Test
  fun onlyTheNewestTasksAreKept() {
    val plan = TaskPlan(session).read(session, (1L..250L).map { task(it) })
    assertEquals(MAX_TASKS, plan.tasks.size)
    assertEquals(51L, plan.tasks.first().id)
  }
}
