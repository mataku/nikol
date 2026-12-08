package io.github.mataku.nikol.ui.core.mac

import io.github.mataku.nikol.ui.core.Spacing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.terminal.BUILTIN_THEMES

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
      MacPopup(onDismiss = { open = false }) {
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
      .popupSurface(colors)
      .padding(vertical = Spacing.xs),
  ) {
    items(entries, key = { if (it is ThemeEntry.Choice) "choice-${it.name}" else (it as ThemeEntry.Divider).key }) { entry ->
      when (entry) {
        is ThemeEntry.Divider -> PickerDivider(colors)
        is ThemeEntry.Choice -> {
          val isSelected = entry.name == selected
          PickerItem(entry.label, isSelected, "theme-item-${entry.name ?: "default"}", text, colors) { onSelect(entry.name) }
        }
      }
    }
  }
}
