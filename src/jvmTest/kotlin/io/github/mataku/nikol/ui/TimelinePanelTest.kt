package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskPlan
import io.github.mataku.nikol.agent.TaskStatus
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TimelinePlan
import io.github.mataku.nikol.state.timelinePlan
import io.github.mataku.nikol.terminal.Theme
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class TimelinePanelTest {
  private val session = "/Users/me/.claude/tasks/00000000-0000-0000-0000-000000000000"

  private fun plan(vararg tasks: AgentTask): TimelinePlan =
    timelinePlan(TabId(1), "Add offline sync to notes", true, TaskPlan(session).read(session, tasks.toList()))!!

  // The plan in the herdr.app timeline screenshot.
  private val screenshot = plan(
    AgentTask(1, "Design the local cache", TaskStatus.IN_PROGRESS),
    AgentTask(2, "Read the current storage layer", TaskStatus.COMPLETED, parent = 1),
    AgentTask(3, "Define the sync queue schema", TaskStatus.IN_PROGRESS, "Comparing a single outbox table with per-entity queues", parent = 1),
    AgentTask(4, "Decide the conflict rule", TaskStatus.PENDING, parent = 1),
    AgentTask(5, "Write the sync queue tests", TaskStatus.PENDING),
    AgentTask(6, "Implement the queue and retry", TaskStatus.PENDING),
    AgentTask(7, "Show sync status in the toolbar", TaskStatus.PENDING),
    AgentTask(8, "Run the full test suite", TaskStatus.PENDING),
  )

  private fun draw(plan: TimelinePlan, width: Int = 280, height: Int = 500, density: Float = 1f): Bitmap {
    val scene = ImageComposeScene(width, height, Density(density)) { TimelinePanel(plan, Theme.DEFAULT, Modifier.fillMaxSize()) }
    try {
      return Bitmap.makeFromImage(scene.render())
    } finally {
      scene.close()
    }
  }

  // The column just inside the left end of the progress bar, above the task rows.
  private fun Bitmap.barStartHas(rgb: Int): Boolean = (0 until 120).any { y -> getColor(18, y) == opaque(rgb) }

  @Test
  fun theBarStartsWithTheColorOfTheFirstLeaf() {
    assertTrue(draw(screenshot).barStartHas(Theme.DEFAULT.timeline.done))
    assertFalse(draw(plan(AgentTask(1, "Only", TaskStatus.PENDING))).barStartHas(Theme.DEFAULT.timeline.done))
    assertTrue(draw(plan(AgentTask(1, "Only", TaskStatus.IN_PROGRESS))).barStartHas(Theme.DEFAULT.timeline.inProgress))
  }

  @Test
  fun aPlanOfTheMostTasksStillDraws() {
    val big = plan(*(1L..200L).map { AgentTask(it, "Task $it", if (it < 50) TaskStatus.COMPLETED else TaskStatus.PENDING) }.toTypedArray())
    assertTrue(draw(big).barStartHas(Theme.DEFAULT.timeline.done))
  }

  @Test
  fun drawsThePanelForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    File(directory, "timeline.png").writeBytes(
      ImageComposeScene(560, 1000, Density(2f)) { TimelinePanel(screenshot, Theme.DEFAULT, Modifier.fillMaxSize()) }
        .let { scene -> try { scene.render().encodeToData()!!.bytes } finally { scene.close() } },
    )
  }
}
