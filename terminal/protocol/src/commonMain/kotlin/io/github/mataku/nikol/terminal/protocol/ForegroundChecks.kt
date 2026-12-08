package io.github.mataku.nikol.terminal.protocol

// The shell hands the terminal to a program a little after the event that starts it, 10 to 70 ms in fish, zsh and bash, so one look at once is not enough.
val FOREGROUND_SETTLE_MILLIS: List<Long> = listOf(0L, 50L, 300L)

// Looks no closer together than this: a shell running short commands in a loop is signalled at the end of each one, hundreds of times a second, and a look for each would change the app's state and fill the server's event log as often.
const val FOREGROUND_MIN_GAP_MILLIS = 200L

// Only while a group outlives its leader, which no event reports the end of.
const val FOREGROUND_FALLBACK_MILLIS = 1000L

private const val CR = 0x0D
private const val LF = 0x0A
private const val CTRL_C = 0x03
private const val CTRL_D = 0x04
private const val CTRL_Z = 0x1A
private const val CTRL_BACKSLASH = 0x1C
private const val ESC = 0x1B
private const val CTRL_BIT = 4

private val LEGACY = setOf(CR, LF, CTRL_C, CTRL_D, CTRL_Z, CTRL_BACKSLASH)

// Under the kitty keyboard protocol a program may get Ctrl+Z as CSI 122;5u rather than 0x1A, and Return as CSI 13u.
private val KITTY_KEY = Regex("\u001b\\[(\\d+)(?::[\\d:]*)?(?:;(\\d+)(?::\\d+)?)?u")
private val CTRL_LETTERS = setOf('c'.code, 'd'.code, 'z'.code, '\\'.code)

fun asksForeground(bytes: ByteArray, length: Int = bytes.size): Boolean {
  var escape = false
  for (i in 0 until length) {
    val byte = bytes[i].toInt() and 0xFF
    if (byte in LEGACY) return true
    if (byte == ESC) escape = true
  }
  return escape && KITTY_KEY.findAll(bytes.decodeToString(0, length)).any { asks(it) }
}

private fun asks(key: MatchResult): Boolean {
  val code = key.groupValues[1].toIntOrNull() ?: return false
  if (code == CR) return true
  val modifiers = (key.groupValues[2].toIntOrNull() ?: 1) - 1
  return code in CTRL_LETTERS && modifiers and CTRL_BIT != 0
}

fun needsFallback(exitedLeader: Int?, group: Int?, isShell: Boolean): Boolean = exitedLeader != null && !isShell && group == exitedLeader

fun lookTimes(now: Long, lastLook: Long?, delays: List<Long> = FOREGROUND_SETTLE_MILLIS): List<Long> {
  val earliest = lastLook?.plus(FOREGROUND_MIN_GAP_MILLIS) ?: Long.MIN_VALUE
  return delays.map { maxOf(now + it, earliest) }.distinct()
}
