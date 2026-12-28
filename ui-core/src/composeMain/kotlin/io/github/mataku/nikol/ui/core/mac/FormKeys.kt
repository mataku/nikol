package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import io.github.mataku.nikol.ui.core.FormKey
import io.github.mataku.nikol.ui.core.FormKeyName
import io.github.mataku.nikol.ui.core.formKey

/** What Return and Escape do in the form around a control. */
class FormAnswers(val submit: () -> Unit, val cancel: () -> Unit)

/** The form a control is in, for its text fields, or null outside one. */
val LocalFormAnswers = compositionLocalOf<FormAnswers?> { null }

/**
 * A form whose keys answer it: Escape or Command-Period runs [onCancel] wherever the keyboard is inside [content], and Return runs [onSubmit] from a text field,
 * which decides by what it holds (see [formKey]).
 */
@Composable
fun FormKeys(onSubmit: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val submit by rememberUpdatedState(onSubmit)
  val cancel by rememberUpdatedState(onCancel)
  val answers = remember { FormAnswers({ submit() }, { cancel() }) }
  CompositionLocalProvider(LocalFormAnswers provides answers) {
    // Return answers only from a text field. A button with the keyboard takes the first Return as its own click but not the repeats of a held key,
    // so a Return taken here would create or save from Cancel.
    Box(modifier.onKeyEvent { answers.take(it, composing = false, severalLines = false, submits = false) }) { content() }
  }
}

/**
 * The keys of the form around a text field with [field]'s text. They are decided here, before the field sees them, since only the field knows whether text is being composed,
 * and none of them goes on to the form after the field: the form would take a Return that committed a composition, or the line break of a field of several lines, as its own.
 */
internal fun Modifier.formField(answers: FormAnswers?, field: TextFieldState, severalLines: Boolean): Modifier {
  if (answers == null) return this
  return onPreviewKeyEvent { answers.take(it, composing = field.composition != null, severalLines = severalLines, submits = true) }
    .onKeyEvent { it.type == KeyEventType.KeyDown && nameOf(it) != null }
}

private fun FormAnswers.take(event: KeyEvent, composing: Boolean, severalLines: Boolean, submits: Boolean): Boolean {
  if (event.type != KeyEventType.KeyDown) return false
  val name = nameOf(event) ?: return false
  when (formKey(name, event.isMetaPressed, event.isShiftPressed || event.isAltPressed || event.isCtrlPressed, composing, severalLines)) {
    FormKey.SUBMIT -> if (submits) submit() else return false
    FormKey.CANCEL -> cancel()
    null -> return false
  }
  return true
}

private fun nameOf(event: KeyEvent): FormKeyName? = when (event.key) {
  Key.Enter, Key.NumPadEnter -> FormKeyName.RETURN
  Key.Escape -> FormKeyName.ESCAPE
  Key.Period -> FormKeyName.PERIOD.takeIf { event.isMetaPressed }
  else -> null
}
