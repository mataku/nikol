package io.github.mataku.nikol.lens.runtime

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** How long ago [since] was, in its largest whole unit, such as `5m` or `2h`; empty under a minute. */
fun agentAge(since: Long, now: Long): String {
  val age = now - since
  return when {
    age < MINUTE -> ""
    age < HOUR -> "${age / MINUTE}m"
    age < DAY -> "${age / HOUR}h"
    else -> "${age / DAY}d"
  }
}

/** Milliseconds until [agentAge] of any of [sinces] may change, or null when there are none. */
// At most a minute even for labels in hours or days: the wait is monotonic and stops while the Mac sleeps, so a longer one would leave the label stale after waking.
fun untilAgeChanges(sinces: Collection<Long>, now: Long): Long? =
  sinces.minOfOrNull { since -> MINUTE - (now - since).coerceAtLeast(0) % MINUTE }
