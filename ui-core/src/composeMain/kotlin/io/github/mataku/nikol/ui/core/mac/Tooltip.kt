package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/** Shows [text] over [content] while the pointer rests on it, in [style] on [background] with a [border]; [content] alone when [text] is null. */
@Composable
expect fun MacTooltip(text: String?, style: TextStyle, background: Color, border: Color, content: @Composable () -> Unit)
