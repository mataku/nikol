package io.github.mataku.nikol.ui.core

enum class FormKeyName { RETURN, ESCAPE, PERIOD }

enum class FormKey { SUBMIT, CANCEL }

/**
 * What a key does to the form around the control it was pressed in, as in a dialog of macOS: Return answers it with its default button, and Escape or
 * Command-Period cancels it. Null leaves the key to the control: in a field of [severalLines] Return is a line break, so Command-Return answers there,
 * and while the input method is [composing], Return and Escape are its own. [otherModifier] is Shift, Option or Control.
 */
fun formKey(name: FormKeyName, command: Boolean, otherModifier: Boolean, composing: Boolean, severalLines: Boolean): FormKey? = when {
  composing || otherModifier -> null
  name == FormKeyName.ESCAPE -> FormKey.CANCEL.takeIf { !command }
  name == FormKeyName.PERIOD -> FormKey.CANCEL.takeIf { command }
  else -> FormKey.SUBMIT.takeIf { command || !severalLines }
}
