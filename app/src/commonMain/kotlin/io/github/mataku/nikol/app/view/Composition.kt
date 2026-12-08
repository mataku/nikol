package io.github.mataku.nikol.app.view

class Composition(private val onChange: () -> Unit = {}, private val onCommit: (String) -> Unit) {
  var text = ""
    private set

  fun compose(composing: String) {
    text = composing
    onChange()
  }

  fun commit(committed: String) {
    text = ""
    onChange()
    if (committed.isNotEmpty()) onCommit(committed)
  }

  fun finish() = commit(text)
}
