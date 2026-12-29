package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.terminal.runtime.ProgramStatus

// Made of Nikol's own words only, with the program's message kept to its own line: a program could otherwise write a line that names another workspace.
val Notice.line: String
  get() = "${verb(kind, blocked?.kind)} in $workspace"

/** The program's own words for what it waits for, or null when it gave none or does not wait. */
val Notice.reason: String?
  get() = blocked?.message?.takeIf { kind == NoticeKind.BLOCKED && it.isNotBlank() }

private fun verb(kind: NoticeKind, blocked: ProgramStatus.Kind?): String = when (kind) {
  NoticeKind.DONE -> "Done"
  NoticeKind.ERROR -> "Failed"
  NoticeKind.BLOCKED -> when (blocked) {
    ProgramStatus.Kind.PERMISSION -> "Waiting for approval"
    ProgramStatus.Kind.QUESTION -> "Waiting for an answer"
    ProgramStatus.Kind.AUTH -> "Waiting for sign-in"
    ProgramStatus.Kind.NONE, null -> "Waiting for you"
  }
}
