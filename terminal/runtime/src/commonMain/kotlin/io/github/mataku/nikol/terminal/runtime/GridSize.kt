package io.github.mataku.nikol.terminal.runtime

data class GridSize(val cols: Int, val rows: Int) {
  init {
    require(cols in 1..MAX && rows in 1..MAX) { "invalid grid size ${cols}x$rows" }
  }

  companion object {
    private const val MAX = 65535
    val DEFAULT = GridSize(80, 24)
  }
}
