package io.github.mataku.nikol.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.keyChord
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyShortcutTest {
  @Test
  fun aChordBecomesTheSameKeyWithItsModifiers() {
    assertEquals(KeyShortcut(Key(KeyEvent.VK_D), meta = true, shift = true), keyShortcutOf(keyChord("cmd+shift+d")!!))
    assertEquals(KeyShortcut(Key(KeyEvent.VK_CLOSE_BRACKET), meta = true, alt = true), keyShortcutOf(keyChord("cmd+alt+]")!!))
  }

  @Test
  fun aKeyNikolCannotNameGetsNoShortcut() {
    assertNull(keyShortcutOf(KeyChord("§", cmd = true)))
  }
}
