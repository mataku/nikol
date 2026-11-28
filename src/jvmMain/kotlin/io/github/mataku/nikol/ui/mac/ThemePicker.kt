package io.github.mataku.nikol.ui.mac

import io.github.mataku.nikol.ui.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.mataku.nikol.terminal.BUILTIN_THEMES

private sealed interface ThemeEntry {
  data class Choice(val name: String?, val label: String) : ThemeEntry

  data class Divider(val key: String) : ThemeEntry
}

@Composable
fun ThemePicker(selected: String?, files: List<String>?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    MacPopupButton(selected ?: "Default", onClick = { open = true }, modifier = Modifier.width(160.dp).testTag("theme-picker"))
    if (open) {
      Popup(onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        ThemePopupContent(selected, entries(files)) {
          open = false
          onSelect(it)
        }
      }
    }
  }
}

private fun entries(files: List<String>?): List<ThemeEntry> = buildList {
  add(ThemeEntry.Choice(null, "Default"))
  add(ThemeEntry.Divider("builtin"))
  BUILTIN_THEMES.forEach { add(ThemeEntry.Choice(it, it)) }
  if (!files.isNullOrEmpty()) add(ThemeEntry.Divider("files"))
  files.orEmpty().forEach { add(ThemeEntry.Choice(it, it)) }
}

@Composable
private fun ThemePopupContent(selected: String?, entries: List<ThemeEntry>, onSelect: (String?) -> Unit) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  LazyColumn(
    Modifier
      .width(200.dp)
      .heightIn(max = 320.dp)
      .shadow(12.dp, PopupShape, clip = false)
      .clip(PopupShape)
      .background(colors.popupFill())
      .border(0.5.dp, colors.border, PopupShape)
      .padding(vertical = 4.dp),
  ) {
    items(entries, key = { if (it is ThemeEntry.Choice) "choice-${it.name}" else (it as ThemeEntry.Divider).key }) { entry ->
      when (entry) {
        is ThemeEntry.Divider -> Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.xs).height(1.dp).background(colors.border))
        is ThemeEntry.Choice -> {
          val isSelected = entry.name == selected
          BasicText(
            entry.label,
            style = if (isSelected) text.copy(color = Color.White) else text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .testTag("theme-item-${entry.name ?: "default"}")
              .fillMaxWidth()
              .padding(horizontal = 4.dp)
              .clip(ControlShape)
              .background(if (isSelected) colors.accent else Color.Transparent)
              .clickable { onSelect(entry.name) }
              .padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}
