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
import androidx.compose.ui.draw.alpha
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
import io.github.mataku.nikol.sound.BUILTIN_SOUNDS
import io.github.mataku.nikol.sound.SoundChoices
import io.github.mataku.nikol.sound.label
import io.github.mataku.nikol.sound.SoundRef

private sealed interface SoundEntry {
  data class Choice(val sound: SoundRef?, val label: String, val tag: String) : SoundEntry

  data class Divider(val key: String) : SoundEntry
}

@Composable
fun SoundPicker(
  selected: SoundRef?,
  choices: SoundChoices?,
  tag: String,
  enabled: Boolean,
  onSelect: (SoundRef?) -> Unit,
  modifier: Modifier = Modifier,
) {
  var open by remember { mutableStateOf(false) }
  Box(modifier.alpha(if (enabled) 1f else 0.4f)) {
    MacPopupButton(selected?.label ?: "None", onClick = { if (enabled) open = true }, modifier = Modifier.width(160.dp).testTag("sound-picker-$tag"))
    if (open) {
      Popup(onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        SoundPopupContent(selected, entries(choices, tag)) {
          open = false
          onSelect(it)
        }
      }
    }
  }
}

private fun entries(choices: SoundChoices?, tag: String): List<SoundEntry> = buildList {
  add(SoundEntry.Choice(null, "None", "sound-item-$tag-none"))
  add(SoundEntry.Divider("builtin"))
  BUILTIN_SOUNDS.map(SoundRef::Builtin).forEach { add(SoundEntry.Choice(it, it.label, "sound-item-$tag-builtin-${it.name}")) }
  if (choices == null) return@buildList
  if (choices.system.isNotEmpty()) add(SoundEntry.Divider("system"))
  choices.system.forEach { add(SoundEntry.Choice(SoundRef.System(it), it, "sound-item-$tag-system-$it")) }
  if (choices.user.isNotEmpty()) add(SoundEntry.Divider("user"))
  choices.user.forEach { add(SoundEntry.Choice(SoundRef.User(it), it, "sound-item-$tag-user-$it")) }
}

@Composable
private fun SoundPopupContent(selected: SoundRef?, entries: List<SoundEntry>, onSelect: (SoundRef?) -> Unit) {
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
    items(entries, key = { if (it is SoundEntry.Choice) it.tag else (it as SoundEntry.Divider).key }) { entry ->
      when (entry) {
        is SoundEntry.Divider -> Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.xs).height(1.dp).background(colors.border))
        is SoundEntry.Choice -> {
          val isSelected = entry.sound == selected
          BasicText(
            entry.label,
            style = if (isSelected) text.copy(color = Color.White) else text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .testTag(entry.tag)
              .fillMaxWidth()
              .padding(horizontal = 4.dp)
              .clip(ControlShape)
              .background(if (isSelected) colors.accent else Color.Transparent)
              .clickable { onSelect(entry.sound) }
              .padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}
