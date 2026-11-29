package io.github.mataku.nikol.ui.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable
fun <T> ChoicePicker(selected: T, choices: List<T>, label: (T) -> String, tag: String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, width: Dp = 160.dp) {
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    MacPopupButton(label(selected), onClick = { open = true }, modifier = Modifier.width(width).testTag(tag))
    if (open) {
      Popup(onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        val colors = LocalMacColors.current
        val text = TextStyle(color = colors.text, fontSize = 13.sp)
        Column(
          Modifier
            .width(width)
            .shadow(12.dp, PopupShape, clip = false)
            .clip(PopupShape)
            .background(colors.popupFill())
            .border(0.5.dp, colors.border, PopupShape)
            .padding(vertical = 4.dp),
        ) {
          for (choice in choices) {
            val isSelected = choice == selected
            BasicText(
              label(choice),
              style = if (isSelected) text.copy(color = Color.White) else text,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .testTag("$tag-item-${label(choice)}")
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .clip(ControlShape)
                .background(if (isSelected) colors.accent else Color.Transparent)
                .clickable {
                  open = false
                  onSelect(choice)
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }
    }
  }
}
