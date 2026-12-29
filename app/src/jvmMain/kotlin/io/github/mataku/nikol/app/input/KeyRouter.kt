package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import java.awt.event.KeyEvent

/** [fromPage] tells a key a web page handed over for nikol's shortcuts, which must never reach the terminal as input. */
class KeyRouter(
  private val run: (Command) -> Unit,
  private val keys: () -> KeyMap = { KeyMap.DEFAULT },
  private val fromPage: (KeyEvent) -> Boolean = { false },
  private val send: (KeyInput) -> Unit,
) {
  private val translator = KeyTranslator()

  fun key(event: KeyEvent): Boolean {
    shortcut(event, keys())?.let {
      run(it)
      return true
    }
    if (fromPage(event)) return true
    return when (val result = translator.translate(event)) {
      is KeyTranslator.Result.Send -> {
        send(result.input)
        true
      }

      KeyTranslator.Result.Consumed -> true

      KeyTranslator.Result.Ignored -> false
    }
  }

  fun reset() = translator.reset()
}
