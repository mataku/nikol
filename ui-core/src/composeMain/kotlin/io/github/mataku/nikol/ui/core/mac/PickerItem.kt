package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.core.Spacing

/** One choice in a picker's popup, filled with the row fill color while [isSelected]. */
@Composable
internal fun PickerItem(label: String, isSelected: Boolean, tag: String, text: TextStyle, colors: MacColors, onClick: () -> Unit) {
  BasicText(
    label,
    style = if (isSelected) text.copy(color = colors.onRowFill) else text,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier
      .testTag(tag)
      .fillMaxWidth()
      .padding(horizontal = Spacing.xs)
      .clip(ControlShape)
      .background(if (isSelected) colors.rowFill else Color.Transparent)
      .macClickable(onClick = onClick)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
  )
}

/** The line between groups of choices in a picker's popup. */
@Composable
internal fun PickerDivider(colors: MacColors) {
  Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.xs).height(1.dp).background(colors.border))
}
