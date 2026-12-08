package io.github.mataku.nikol.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.type
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.input.awtKeyCodeOf
import io.github.mataku.nikol.app.input.keyChordOf

// Read from Compose's own event rather than the AWT one under it, which events made in tests do not have.
internal fun KeyEvent.chord(): KeyChord? =
  if (type != KeyEventType.KeyDown) null else keyChordOf(key.nativeKeyCode, isMetaPressed, isShiftPressed, isAltPressed, isCtrlPressed)

/** The same keys as a menu item's shortcut, or null for a key nikol cannot name. */
fun keyShortcutOf(chord: KeyChord): KeyShortcut? =
  awtKeyCodeOf(chord)?.let { KeyShortcut(Key(it), ctrl = chord.ctrl, meta = chord.cmd, alt = chord.alt, shift = chord.shift) }
