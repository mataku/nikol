package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/**
 * A click target without the gray overlay Compose draws on hover and press, which macOS controls and rows never show.
 * A component that changes when pressed reads [interactionSource] itself.
 */
fun Modifier.macClickable(
  interactionSource: MutableInteractionSource? = null,
  enabled: Boolean = true,
  role: Role? = null,
  onClick: () -> Unit,
): Modifier = clickable(interactionSource = interactionSource, indication = null, enabled = enabled, role = role, onClick = onClick)
