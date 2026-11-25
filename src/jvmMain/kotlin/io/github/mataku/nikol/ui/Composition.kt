package io.github.mataku.nikol.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Composition(private val onCommit: (String) -> Unit) {
  var text by mutableStateOf("")
    private set

  fun compose(composing: String) {
    text = composing
  }

  fun commit(committed: String) {
    text = ""
    if (committed.isNotEmpty()) onCommit(committed)
  }

  fun finish() = commit(text)
}
