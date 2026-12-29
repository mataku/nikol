package io.github.mataku.nikol.app.agent

import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import io.github.mataku.nikol.app.text.titleTopic
import io.github.mataku.nikol.lens.core.visibleText

// Declaration order is the sort order of the sidebar, most urgent first.
enum class AgentMark { BLOCKED, ERROR_UNREAD, IDLE_UNREAD, WORKING, IDLE }

data class StatusRecord(
  val id: String,
  val state: State,
  val kind: ProgramStatus.Kind,
  val progress: Int?,
  val app: String,
  val title: String,
  val message: String,
  val created: Long,
  val updated: Long,
  val stateSince: Long = 0,
  val seen: Boolean = false,
  val ended: Boolean = false,
) {
  val mark: AgentMark
    get() = when (state) {
      State.BLOCKED -> AgentMark.BLOCKED
      State.ERROR -> if (seen) AgentMark.IDLE else AgentMark.ERROR_UNREAD
      State.DONE -> if (seen) AgentMark.IDLE else AgentMark.IDLE_UNREAD
      State.WORKING -> AgentMark.WORKING
      State.IDLE, State.CLEAR -> AgentMark.IDLE
    }

  val isUnread: Boolean get() = mark == AgentMark.ERROR_UNREAD || mark == AgentMark.IDLE_UNREAD
}

data class AgentRow(
  val id: String,
  val name: String,
  val app: String,
  val mark: AgentMark,
  val message: String,
  val progress: Int?,
  val children: List<AgentRow>,
  val stateSince: Long? = null,
) {
  val urgency: AgentMark = (children.map { it.urgency } + mark).min()

  val isWorking: Boolean get() = mark == AgentMark.WORKING || children.any { it.isWorking }
}

data class AgentRecords(val records: Map<String, StatusRecord> = emptyMap()) {
  val isEmpty: Boolean get() = records.isEmpty()

  val hasUnread: Boolean get() = records.values.any { it.isUnread }

  val isBlocked: Boolean get() = records.values.any { it.state == State.BLOCKED }

  /** The most urgent way a program here waits for the user, or null when none does: it asks for input, failed, or finished unseen. */
  val waiting: AgentMark? get() = records.values.map { it.mark }.filter { it < AgentMark.WORKING }.minOrNull()

  val isRunning: Boolean get() = records.values.any { !it.ended }

  // Built once per value rather than per row: the rows are read on every change of state, a title spinner's included, and a
  // terminal may hold up to [LIMIT] records, so finding each record's children by a scan of all of them grew with the square.
  private val parents: Map<String, String?> by lazy { records.keys.associateWith(::findParent) }

  private val children: Map<String, List<StatusRecord>> by lazy {
    records.values.filter { it.id.isNotEmpty() }.groupBy { parents[it.id] ?: "" }
  }

  /** [order] must grow with every report; it decides which record is the oldest. [at] is the wall clock time of the report. */
  fun report(status: ProgramStatus, order: Long, at: Long = 0): AgentRecords {
    if (status.state == State.CLEAR) return clear(status.id)
    val before = records[status.id]
    val record = StatusRecord(
      id = status.id,
      state = status.state,
      kind = status.kind,
      progress = status.progress,
      app = visibleText(status.app),
      title = visibleText(status.title),
      message = visibleText(status.message),
      created = before?.created ?: order,
      updated = order,
      stateSince = if (before != null && before.state == status.state) before.stateSince else at,
    )
    var next = records + (status.id to record)
    if (next.size > LIMIT) next = next - next.values.minBy { it.updated }.id
    return AgentRecords(next)
  }

  fun programEnded(): AgentRecords {
    if (records.values.all { it.ended && it.isUnread }) return this
    return AgentRecords(records.filterValues { it.isUnread }.mapValues { (_, record) -> record.copy(ended = true) })
  }

  fun seen(): AgentRecords {
    if (!hasUnread) return this
    return AgentRecords(records.filterValues { !(it.ended && it.isUnread) }.mapValues { (_, record) -> if (record.isUnread) record.copy(seen = true) else record })
  }

  val rowIds: List<String>
    get() = if ("" in records) listOf("") else children[""].orEmpty().map { it.id }

  val agents: List<AgentRow> get() = agents("")

  fun agents(terminalTitle: String, directoryName: String = "", restoredTitle: String = ""): List<AgentRow> {
    val root = records[""]
    val tops = children[""].orEmpty()
    if (root == null) return sorted(tops.map { row(it, "") })
    val name = root.title.ifEmpty { restoredTitle.ifEmpty { sessionTopic(terminalTitle, directoryName) } }
    return listOf(row(if (name != root.title) root.copy(title = name) else root, ""))
  }

  /** The name the program gave its session, through its report or the terminal title; empty when it gave none. */
  fun ownName(terminalTitle: String, directoryName: String = ""): String {
    val root = records[""] ?: return ""
    return root.title.ifEmpty { sessionTopic(terminalTitle, directoryName) }
  }

  private fun clear(id: String): AgentRecords =
    if (id.isEmpty()) AgentRecords() else AgentRecords(records.filterKeys { it != id && !it.startsWith("$id/") })

  private fun findParent(id: String): String? {
    var at = id.lastIndexOf('/')
    while (at > 0) {
      val candidate = id.substring(0, at)
      if (candidate in records) return candidate
      at = candidate.lastIndexOf('/')
    }
    return null
  }

  private fun row(record: StatusRecord, inheritedApp: String): AgentRow {
    val app = record.app.ifEmpty { inheritedApp }
    return AgentRow(
      id = record.id,
      name = nameOf(record, app),
      app = app,
      mark = record.mark,
      message = if (record.state == State.BLOCKED) record.message else "",
      progress = record.progress,
      children = sorted(children[record.id].orEmpty().map { row(it, app) }),
      stateSince = record.stateSince,
    )
  }

  private fun sorted(rows: List<AgentRow>): List<AgentRow> =
    rows.sortedWith(compareBy<AgentRow> { it.urgency }.thenBy { records.getValue(it.id).created })

  companion object {
    const val LIMIT = 256

    private val appNames = mapOf("claude-code" to "Claude Code", "codex" to "Codex")

    private fun nameOf(record: StatusRecord, app: String): String {
      val fromId = visibleText(record.id.substringAfterLast('/'))
      return when {
        record.title.isNotEmpty() -> record.title
        fromId.isNotEmpty() -> fromId
        app.isNotEmpty() -> appNames[app] ?: app
        else -> "Program"
      }
    }

    private fun sessionTopic(terminalTitle: String, directoryName: String): String {
      val topic = titleTopic(terminalTitle)
      if (directoryName.isEmpty()) return topic
      // Codex titles end with " | <directory>", which the workspace heading already shows.
      return if (topic == directoryName) "" else topic.removeSuffix(" | $directoryName").trimEnd()
    }
  }
}
