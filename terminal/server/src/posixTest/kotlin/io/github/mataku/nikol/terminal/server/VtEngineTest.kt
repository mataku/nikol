package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.WindowSize
import kotlin.test.Test
import kotlin.test.assertEquals

class VtEngineTest {
  // The server parses what programs send as the app does, and answers them once the app is closed: with these media, any program could make it read local files and learn from the reply whether they exist.
  @Test
  fun acceptsNoKittyImageMediaButDirectData() {
    val engine = VtEngine(WindowSize(20, 5, 10, 20), TerminalColors(0xffffff, 0, 0xffffff, IntArray(TerminalColors.PALETTE_SIZE)), reply = {})
    try {
      assertEquals(false to false, engine.kittyImageMedia())
    } finally {
      engine.close()
    }
  }
}
