package io.github.mataku.nikol.state

import io.github.mataku.nikol.delegation.workspaceOfTerminal
import io.github.mataku.nikol.notice.FoundNotice
import io.github.mataku.nikol.notice.NoticeKind
import io.github.mataku.nikol.notice.noticesToShow
import io.github.mataku.nikol.notice.soundKindOf

/** The notices a terminal's status changes show, numbered from [firstId], and the kind whose sound plays, if any. */
data class TerminalNotices(val notices: List<Notice>, val sound: NoticeKind?)

/** Null when the settings show none of [found], or [terminal] is in no workspace. */
fun terminalNotices(state: AppState, terminal: TerminalId, found: List<FoundNotice>, firstId: Int): TerminalNotices? {
  val workspace = state.workspaceOfTerminal(terminal) ?: return null
  val info = state.terminals[terminal] ?: return null
  val shown = noticesToShow(found, state.settings.notices, info.worker)
  if (shown.isEmpty()) return null
  val tab = workspace.tabs.first { it.terminal == terminal }.id
  val rows = info.agentRows().associateBy { it.id }
  val notices = shown.mapIndexed { index, notice -> Notice(NoticeId(firstId + index), notice.kind, tab, rows[notice.id]?.name.orEmpty(), state.workspaceName(workspace)) }
  val watched = state.windowFocused && state.active == terminal
  return TerminalNotices(notices, soundKindOf(shown, quietDone = watched || info.worker))
}
