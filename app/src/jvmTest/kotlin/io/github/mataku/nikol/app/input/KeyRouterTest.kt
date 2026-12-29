package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.terminal.runtime.engine.GhosttyKey
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyRouterTest {
  private val commands = ArrayList<Command>()
  private val sent = ArrayList<KeyInput>()
  private val router = KeyRouter(run = { commands += it }, send = { sent += it })
  private val source = Canvas()

  private fun event(id: Int, code: Int, char: Char, modifiers: Int = 0) = KeyEvent(source, id, 0, modifiers, code, char)

  @Test
  fun commandShortcutsRunCommandsAndSendNothing() {
    assertTrue(router.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_C, 'c', InputEvent.META_DOWN_MASK)))
    assertTrue(router.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_V, 'v', InputEvent.META_DOWN_MASK)))
    assertEquals(listOf<Command>(Command.Copy, Command.Paste), commands)
    assertTrue(sent.isEmpty())
  }

  @Test
  fun aCommandKeyFromAPageRunsAShortcutButNeverReachesTheTerminal() {
    val fromPage = KeyRouter(run = { commands += it }, fromPage = { true }, send = { sent += it })
    assertTrue(fromPage.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_C, 'c', InputEvent.META_DOWN_MASK)))
    assertTrue(fromPage.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, '\n', InputEvent.META_DOWN_MASK)))
    assertTrue(fromPage.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_BACK_SPACE, '\b', InputEvent.META_DOWN_MASK)))
    assertEquals(listOf<Command>(Command.Copy), commands)
    assertTrue(sent.isEmpty())
  }

  @Test
  fun typedKeysAreSentToTheTerminal() {
    assertTrue(router.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_A, 'a')))
    assertTrue(router.key(event(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 'a')))
    assertEquals(listOf(GhosttyKey.A), sent.map { it.key })
    assertEquals("a", sent.single().text)
    assertTrue(commands.isEmpty())
  }

  @Test
  fun otherCommandKeysAreLeftToTheSystem() {
    assertFalse(router.key(event(KeyEvent.KEY_PRESSED, KeyEvent.VK_E, 'e', InputEvent.META_DOWN_MASK)))
    assertTrue(sent.isEmpty() && commands.isEmpty())
  }
}
