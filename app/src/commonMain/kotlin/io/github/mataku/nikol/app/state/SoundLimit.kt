package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind

const val SOUND_GAP_MILLIS = 2_000L

/**
 * Lets the sound of a kind play once in [SOUND_GAP_MILLIS] for each terminal: a program's output alone reports a status, so one that keeps
 * switching between two would otherwise ring without end. The gap counts from the last sound played, so that a flood is still heard now and then.
 * A sound held back is dropped, not played later: its notice still shows, and the same sound was heard less than [SOUND_GAP_MILLIS] before.
 */
class SoundLimit {
  private val played = HashMap<TerminalId, MutableMap<NoticeKind, Long>>()

  /** Whether the sound may play at [now], on a clock that never goes back; when it may, it counts as played. */
  fun plays(terminal: TerminalId, kind: NoticeKind, now: Long): Boolean {
    val kinds = played.getOrPut(terminal, ::HashMap)
    val last = kinds[kind]
    if (last != null && now - last < SOUND_GAP_MILLIS) return false
    kinds[kind] = now
    return true
  }

  fun forget(terminal: TerminalId) {
    played -= terminal
  }
}
