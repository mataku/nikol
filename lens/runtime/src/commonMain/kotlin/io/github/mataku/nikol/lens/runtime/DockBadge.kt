package io.github.mataku.nikol.lens.runtime

const val MAX_DOCK_BADGE_COUNT = 99_999
private const val MAX_DOCK_BADGE_SHOWN = 999

/** The counts the Dock adds up: the lenses' only while [showLenses], since the user can hide them in the settings, and nikol's own [waiting]. */
fun dockBadgeCounts(lenses: List<Int>, waiting: Int, showLenses: Boolean): List<Int> = if (showLenses) lenses + waiting else listOf(waiting)

fun dockBadgeLabel(counts: Collection<Int>): String? {
  val sum = counts.sumOf { it.coerceIn(0, MAX_DOCK_BADGE_COUNT).toLong() }
  return when {
    sum <= 0 -> null
    sum > MAX_DOCK_BADGE_SHOWN -> "$MAX_DOCK_BADGE_SHOWN+"
    else -> sum.toString()
  }
}
