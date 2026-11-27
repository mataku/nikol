package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskPlan
import io.github.mataku.nikol.agent.TaskStatus
import io.github.mataku.nikol.terminal.directoryName
import kotlin.math.roundToInt

enum class TimelineStatus { PENDING, IN_PROGRESS, BLOCKED, DONE }

/** [share] is the part of the whole plan the task stands for: siblings share their parent's part equally. */
data class TimelineTask(
  val id: Long,
  val title: String,
  val status: TimelineStatus,
  val note: String?,
  val share: Double,
  val children: List<TimelineTask> = emptyList(),
)

data class TimelinePlan(val tab: TabId, val name: String, val focused: Boolean, val tasks: List<TimelineTask>) {
  /** The tasks without subtasks, in order; progress counts only these. */
  val leaves: List<TimelineTask> = tasks.flatMap(::leavesOf)

  val done: Int = leaves.count { it.status == TimelineStatus.DONE }

  val total: Int = leaves.size

  // A plan with a task left is never shown as 100%.
  val percent: Int = leaves.filter { it.status == TimelineStatus.DONE }.sumOf { it.share }
    .let { (it * 100).roundToInt() }
    .let { if (done < total) it.coerceAtMost(99) else it }
}

const val MAX_TIMELINE_DEPTH = 4

private fun leavesOf(task: TimelineTask): List<TimelineTask> = if (task.children.isEmpty()) listOf(task) else task.children.flatMap(::leavesOf)

/** The task plans of the agents in the workspace on screen, in tab order. */
val AppState.timeline: List<TimelinePlan>
  get() {
    val workspace = currentWorkspace ?: return emptyList()
    return workspace.tabs.mapNotNull { tab ->
      val info = terminals[tab.terminal]
      val plan = info?.tasks ?: return@mapNotNull null
      // The agent's name in the sidebar is the session's topic; the tab name is only "Claude Code".
      val name = info.agent.agents(info.title, directoryName(info.directory)).firstOrNull()?.name ?: tabName(workspace, tab)
      timelinePlan(tab.id, name, tab.id == workspace.activeTab, plan)
    }
  }

fun timelinePlan(tab: TabId, name: String, focused: Boolean, plan: TaskPlan): TimelinePlan? {
  val shown = plan.shown
  if (shown.isEmpty()) return null
  val parents = parentsOf(shown)
  val children = shown.groupBy { parents[it.id] }

  fun build(task: AgentTask, share: Double): TimelineTask {
    val below = children[task.id].orEmpty()
    val built = below.map { build(it, share / below.size) }
    val status = if (built.isEmpty()) leafStatus(plan, task) else groupStatus(task, built)
    return TimelineTask(task.id, task.title, status, task.activity?.takeIf { status == TimelineStatus.IN_PROGRESS }, share, built)
  }

  val roots = children[null].orEmpty()
  return TimelinePlan(tab, name, focused, roots.map { build(it, 1.0 / roots.size) })
}

// A parent the plan does not show leaves the task at the top level, and so does a parent in a loop or below the deepest level.
private fun parentsOf(tasks: List<AgentTask>): Map<Long, Long?> {
  val ids = tasks.mapTo(HashSet()) { it.id }
  val childrenOf = tasks.groupBy { task -> task.parent?.takeIf { it in ids } }
  val parents = HashMap<Long, Long?>()

  fun place(id: Long, parent: Long?, depth: Int) {
    if (id in parents) return
    parents[id] = parent
    if (depth < MAX_TIMELINE_DEPTH) childrenOf[id].orEmpty().forEach { place(it.id, id, depth + 1) }
  }

  childrenOf[null].orEmpty().forEach { place(it.id, null, 1) }
  tasks.forEach { place(it.id, null, 1) }
  return parents
}

private fun leafStatus(plan: TaskPlan, task: AgentTask): TimelineStatus = when {
  task.status == TaskStatus.COMPLETED -> TimelineStatus.DONE
  plan.isBlocked(task) -> TimelineStatus.BLOCKED
  task.status == TaskStatus.IN_PROGRESS -> TimelineStatus.IN_PROGRESS
  else -> TimelineStatus.PENDING
}

// A parent shows what its subtasks add up to; its own in_progress only counts while none of them has started.
private fun groupStatus(task: AgentTask, children: List<TimelineTask>): TimelineStatus {
  val statuses = children.map { it.status }
  return when {
    statuses.all { it == TimelineStatus.DONE } -> TimelineStatus.DONE
    TimelineStatus.IN_PROGRESS in statuses -> TimelineStatus.IN_PROGRESS
    TimelineStatus.BLOCKED in statuses -> TimelineStatus.BLOCKED
    TimelineStatus.DONE in statuses || task.status == TaskStatus.IN_PROGRESS -> TimelineStatus.IN_PROGRESS
    else -> TimelineStatus.PENDING
  }
}

/** The plan of the tab on screen, otherwise the first plan in tab order, so that the panel stays while a shell tab is in front. */
fun shownPlan(plans: List<TimelinePlan>): TimelinePlan? = plans.firstOrNull { it.focused } ?: plans.firstOrNull()

/**
 * [first] and [last] say whether the task opens or closes the rail at its own depth: a first subtask branches off its parent's rail.
 * [rails] holds, for each shallower depth, whether that rail goes on below the row.
 */
data class TimelineRow(val task: TimelineTask, val depth: Int, val first: Boolean, val last: Boolean, val rails: List<Boolean>)

fun timelineRows(plan: TimelinePlan): List<TimelineRow> {
  val rows = ArrayList<TimelineRow>()

  fun add(tasks: List<TimelineTask>, rails: List<Boolean>) {
    tasks.forEachIndexed { i, task ->
      val last = i == tasks.lastIndex
      rows += TimelineRow(task, rails.size, i == 0, last, rails)
      add(task.children, rails + !last)
    }
  }

  add(plan.tasks, emptyList())
  return rows
}

data class ProgressSegment(val status: TimelineStatus, val share: Double)

fun progressSegments(plan: TimelinePlan): List<ProgressSegment> = plan.leaves.map { ProgressSegment(it.status, it.share) }
