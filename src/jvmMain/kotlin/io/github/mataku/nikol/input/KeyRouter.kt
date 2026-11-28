package io.github.mataku.nikol.input

import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.vt.KeyInput
import java.awt.event.KeyEvent

class KeyRouter(private val run: (Command) -> Unit, private val keys: () -> KeyMap = { KeyMap.DEFAULT }, private val send: (KeyInput) -> Unit) {
  private val translator = KeyTranslator()

  fun key(event: KeyEvent): Boolean {
    shortcut(event, keys())?.let {
      run(it)
      return true
    }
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
