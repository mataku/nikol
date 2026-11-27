package io.github.mataku.nikol.agent

/**
 * A task list as last read from the directory [list], with the tasks of finished plans left out.
 *
 * Claude Code keeps completed tasks in the list when the agent starts a new plan, and numbers new tasks after every earlier one.
 * A plan is taken as finished when every task in it was seen completed, so the tasks up to [hiddenThrough] go once a newer task appears.
 * A session first read after its plan finished and a new one started shows both, because the list alone does not tell them apart.
 */
data class TaskPlan(
  val list: String,
  val tasks: List<AgentTask> = emptyList(),
  val hiddenThrough: Long = 0,
) {
  val shown: List<AgentTask> get() = tasks.filter { it.id > hiddenThrough }

  private val unfinished: Set<Long> by lazy { tasks.filter { it.status != TaskStatus.COMPLETED }.mapTo(HashSet()) { it.id } }

  val isFinished: Boolean get() = shown.isNotEmpty() && shown.all { it.status == TaskStatus.COMPLETED }

  fun read(list: String, tasks: List<AgentTask>): TaskPlan {
    val sorted = tasks.distinctBy { it.id }.sortedBy { it.id }.takeLast(MAX_TASKS)
    if (list != this.list) return TaskPlan(list, sorted)
    val last = shown.maxOfOrNull { it.id }
    val hidden = if (isFinished && last != null && sorted.any { it.id > last }) last else hiddenThrough
    return TaskPlan(list, sorted, hidden)
  }

  /** Whether the task is waiting on another one that is not completed. A task the list no longer has does not block. */
  fun isBlocked(task: AgentTask): Boolean {
    if (task.status == TaskStatus.COMPLETED) return false
    return task.blockedBy.any { it in unfinished }
  }
}
