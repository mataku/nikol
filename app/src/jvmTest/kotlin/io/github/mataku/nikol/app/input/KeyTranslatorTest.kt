package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.terminal.runtime.engine.GhosttyKey
import io.github.mataku.nikol.terminal.runtime.engine.KeyAction
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import java.awt.Component
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyTranslatorTest {
  private val source = object : Component() {}
  private val translator = KeyTranslator()

  private fun event(id: Int, code: Int, char: Char, modifiers: Int = 0) =
    translator.translate(KeyEvent(source, id, 0, modifiers, code, char))

  private fun press(code: Int, char: Char, modifiers: Int = 0) = event(KeyEvent.KEY_PRESSED, code, char, modifiers)

  private fun type(char: Char, modifiers: Int = 0) = event(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, char, modifiers)

  private fun release(code: Int, char: Char) = event(KeyEvent.KEY_RELEASED, code, char)

  @Test
  fun aTypedLetterIsSentOnceWithItsKey() {
    assertEquals(KeyTranslator.Result.Consumed, press(KeyEvent.VK_A, 'a'))
    assertEquals(send(KeyInput(GhosttyKey.A, text = "a", unshifted = 'a'.code)), type('a'))
  }

  @Test
  fun shiftedTextKeepsTheUnshiftedKey() {
    press(KeyEvent.VK_A, 'A', InputEvent.SHIFT_DOWN_MASK)
    assertEquals(
      send(KeyInput(GhosttyKey.A, mods = KeyMods.SHIFT, consumedMods = KeyMods.SHIFT, text = "A", unshifted = 'a'.code)),
      type('A', InputEvent.SHIFT_DOWN_MASK),
    )
  }

  @Test
  fun controlLettersAreSentOnPressAndTheirTypedEventIsDropped() {
    assertEquals(
      send(KeyInput(GhosttyKey.C, mods = KeyMods.CTRL, unshifted = 'c'.code)),
      press(KeyEvent.VK_C, '\u0003', InputEvent.CTRL_DOWN_MASK),
    )
    assertEquals(KeyTranslator.Result.Consumed, type('\u0003', InputEvent.CTRL_DOWN_MASK))
  }

  @Test
  fun functionKeysAreSentOnPress() {
    assertEquals(send(KeyInput(GhosttyKey.ENTER)), press(KeyEvent.VK_ENTER, '\n'))
    assertEquals(KeyTranslator.Result.Consumed, type('\n'))
    release(KeyEvent.VK_ENTER, '\n')
    assertEquals(send(KeyInput(GhosttyKey.ARROW_UP)), press(KeyEvent.VK_UP, KeyEvent.CHAR_UNDEFINED))
    assertEquals(send(KeyInput(GhosttyKey.F1 + 4)), press(KeyEvent.VK_F5, KeyEvent.CHAR_UNDEFINED))
    assertEquals(send(KeyInput(GhosttyKey.BACKSPACE)), press(KeyEvent.VK_BACK_SPACE, '\b'))
    assertEquals(
      send(KeyInput(GhosttyKey.ENTER, mods = KeyMods.SHIFT)),
      press(KeyEvent.VK_ENTER, '\n', InputEvent.SHIFT_DOWN_MASK),
    )
  }

  @Test
  fun heldKeysRepeatAndReleaseOnce() {
    press(KeyEvent.VK_J, 'j')
    type('j')
    press(KeyEvent.VK_J, 'j')
    assertEquals(KeyAction.REPEAT, (type('j') as KeyTranslator.Result.Send).input.action)
    assertEquals(KeyAction.RELEASE, (release(KeyEvent.VK_J, 'j') as KeyTranslator.Result.Send).input.action)
    assertEquals(KeyTranslator.Result.Ignored, release(KeyEvent.VK_J, 'j'))
  }

  @Test
  fun resetForgetsKeysWhoseReleaseWentElsewhere() {
    press(KeyEvent.VK_ENTER, '\n')
    translator.reset()
    assertEquals(KeyAction.PRESS, (press(KeyEvent.VK_ENTER, '\n') as KeyTranslator.Result.Send).input.action)
  }

  @Test
  fun releasesWithoutAPressAreIgnored() {
    assertEquals(KeyTranslator.Result.Ignored, release(KeyEvent.VK_A, 'a'))
  }

  @Test
  fun commandCombinationsAndModifierKeysAreLeftToTheApp() {
    assertEquals(KeyTranslator.Result.Ignored, press(KeyEvent.VK_Q, 'q', InputEvent.META_DOWN_MASK))
    assertEquals(KeyTranslator.Result.Ignored, press(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED, InputEvent.SHIFT_DOWN_MASK))
  }

  @Test
  fun textWithoutAMatchingPressIsStillSent() {
    assertEquals(send(KeyInput(GhosttyKey.UNIDENTIFIED, text = "é")), type('é'))
  }

  @Test
  fun optionTextIsSentAsText() {
    press(KeyEvent.VK_A, 'å', InputEvent.ALT_DOWN_MASK)
    assertEquals(
      send(KeyInput(GhosttyKey.A, mods = KeyMods.ALT, consumedMods = KeyMods.ALT, text = "å", unshifted = 'a'.code)),
      type('å', InputEvent.ALT_DOWN_MASK),
    )
  }

  private fun send(input: KeyInput): KeyTranslator.Result = KeyTranslator.Result.Send(input)
}
