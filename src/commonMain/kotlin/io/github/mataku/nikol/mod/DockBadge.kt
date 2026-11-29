package io.github.mataku.nikol.mod

const val MAX_DOCK_BADGE_COUNT = 99_999
private const val MAX_DOCK_BADGE_SHOWN = 999

fun dockBadgeLabel(counts: Collection<Int>): String? {
  val sum = counts.sumOf { it.coerceIn(0, MAX_DOCK_BADGE_COUNT).toLong() }
  return when {
    sum <= 0 -> null
    sum > MAX_DOCK_BADGE_SHOWN -> "$MAX_DOCK_BADGE_SHOWN+"
    else -> sum.toString()
  }
}
