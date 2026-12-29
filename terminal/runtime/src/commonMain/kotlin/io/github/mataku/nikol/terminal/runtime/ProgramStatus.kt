package io.github.mataku.nikol.terminal.runtime

data class ProgramStatus(
  val state: State,
  val kind: Kind,
  val progress: Int?,
  val id: String,
  val app: String,
  val title: String,
  val message: String,
) {
  enum class State { IDLE, WORKING, DONE, BLOCKED, ERROR, CLEAR }

  enum class Kind { NONE, PERMISSION, QUESTION, AUTH }
}
