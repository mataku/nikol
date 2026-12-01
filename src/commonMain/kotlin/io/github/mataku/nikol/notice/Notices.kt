package io.github.mataku.nikol.notice

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.terminal.ProgramStatus.State

data class FoundNotice(val kind: NoticeKind, val id: String)

const val MAX_NOTICES = 3

fun noticesBetween(before: AgentRecords, after: AgentRecords): List<FoundNotice> = after.rowIds.mapNotNull { id ->
  val record = after.records.getValue(id)
  val kind = noticeKindOf(record.state) ?: return@mapNotNull null
  if (before.records[id]?.state == record.state) null else FoundNotice(kind, id)
}

private fun noticeKindOf(state: State): NoticeKind? = when (state) {
  State.DONE -> NoticeKind.DONE
  State.ERROR -> NoticeKind.ERROR
  State.BLOCKED -> NoticeKind.BLOCKED
  State.IDLE, State.WORKING, State.CLEAR -> null
}

fun soundKindOf(found: List<FoundNotice>, watched: Boolean): NoticeKind? =
  found.map { it.kind }.filterNot { watched && it == NoticeKind.DONE }.minOrNull()
