package io.github.mataku.nikol.app.notice

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.settings.core.NoticeSettings
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State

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

fun noticesToShow(found: List<FoundNotice>, settings: NoticeSettings, worker: Boolean): List<FoundNotice> =
  found.filter { settings[it.kind].enabled && !(worker && it.kind == NoticeKind.DONE && !settings.workerDone) }

fun soundKindOf(found: List<FoundNotice>, quietDone: Boolean): NoticeKind? =
  found.map { it.kind }.filterNot { quietDone && it == NoticeKind.DONE }.minOrNull()
