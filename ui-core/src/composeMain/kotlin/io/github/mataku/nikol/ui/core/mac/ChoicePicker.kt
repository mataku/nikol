package io.github.mataku.nikol.ui.core.mac

import io.github.mataku.nikol.ui.core.Spacing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun <T> ChoicePicker(
  selected: T,
  choices: List<T>,
  label: (T) -> String,
  tag: String,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  width: Dp = 160.dp,
  enabled: Boolean = true,
  takesFocus: Boolean = true,
) {
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    val button = Modifier.width(width).testTag(tag).then(if (takesFocus) Modifier else Modifier.focusProperties { canFocus = false })
    MacPopupButton(label(selected), onClick = { open = true }, modifier = button, enabled = enabled)
    if (open) {
      MacPopup(onDismiss = { open = false }, focusable = takesFocus) {
        val colors = LocalMacColors.current
        val text = TextStyle(color = colors.text, fontSize = 13.sp)
        Column(
          Modifier
            .width(width)
            .popupSurface(colors)
            .padding(vertical = Spacing.xs),
        ) {
          for (choice in choices) {
            val isSelected = choice == selected
            PickerItem(label(choice), isSelected, "$tag-item-${label(choice)}", text, colors) {
              open = false
              onSelect(choice)
            }
          }
        }
      }
    }
  }
}
