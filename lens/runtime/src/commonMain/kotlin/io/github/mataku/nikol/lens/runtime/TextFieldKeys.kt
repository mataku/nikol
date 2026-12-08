package io.github.mataku.nikol.lens.runtime

enum class TextFieldKey { SUBMIT, CANCEL, TO_FIELD }

/** [key] is the key's name, such as `enter`; [modified] is whether Command, Option, Control or Shift was held. */
// Every key goes to the IME while it composes, so that Enter picks a candidate instead of ending the field.
fun textFieldKey(key: String, modified: Boolean, composing: Boolean): TextFieldKey {
  if (composing || modified) return TextFieldKey.TO_FIELD
  return when (key) {
    "enter" -> TextFieldKey.SUBMIT
    "escape" -> TextFieldKey.CANCEL
    else -> TextFieldKey.TO_FIELD
  }
}
