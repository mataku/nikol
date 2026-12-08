package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.mataku.nikol.ui.core.Spacing

/** A button of [FormButtons]; [tag] is its test tag. */
data class FormButton(val label: String, val onClick: () -> Unit, val tag: String? = null)

/**
 * The row of buttons under a form, laid out as macOS lays out a sheet's: [primary], the button that answers the form, ends the row filled with the
 * accent, [cancel] sits to its left, and [leading], such as Delete… or Show in Finder, starts the row apart from them.
 */
@Composable
fun FormButtons(cancel: FormButton, modifier: Modifier = Modifier, primary: FormButton? = null, leading: List<FormButton> = emptyList()) {
  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    leading.forEach { Button(it, prominent = false) }
    Spacer(Modifier.weight(1f))
    Button(cancel, prominent = false)
    primary?.let { Button(it, prominent = true) }
  }
}

@Composable
private fun Button(button: FormButton, prominent: Boolean) {
  PushButton(button.label, button.onClick, prominent, button.tag?.let { Modifier.testTag(it) } ?: Modifier)
}
