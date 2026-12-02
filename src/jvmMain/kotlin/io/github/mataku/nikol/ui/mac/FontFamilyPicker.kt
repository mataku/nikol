package io.github.mataku.nikol.ui.mac

import io.github.mataku.nikol.ui.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.fontChoices

@Composable
fun FontFamilyPicker(
  selected: String?,
  families: List<String>?,
  defaultLabel: String,
  onSelect: (String?) -> Unit,
  modifier: Modifier = Modifier,
  tag: String = "font-picker",
) {
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    MacPopupButton(selected ?: defaultLabel, onClick = { open = true }, modifier = Modifier.testTag(tag))
    if (open) {
      MacPopup(onDismiss = { open = false }) {
        FontPopupContent(selected, families, defaultLabel) {
          open = false
          onSelect(it)
        }
      }
    }
  }
}

@Composable
private fun FontPopupContent(selected: String?, families: List<String>?, defaultLabel: String, onSelect: (String?) -> Unit) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  val field = rememberTextFieldState()
  val query by remember { derivedStateOf { field.text.toString() } }
  val choices = remember(families, query) { families?.let { fontChoices(it, query) } }
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) { focusRequester.requestFocus() }
  Column(
    Modifier
      .width(220.dp)
      .popupSurface(colors),
  ) {
    Box(Modifier.fillMaxWidth().background(colors.text.copy(alpha = 0.06f)).padding(horizontal = Spacing.m, vertical = Spacing.s)) {
      if (query.isEmpty()) BasicText("Search", style = text.copy(color = colors.mutedText))
      BasicTextField(
        field,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = text,
        cursorBrush = SolidColor(colors.text),
        modifier = Modifier.fillMaxWidth().testTag("font-filter").focusRequester(focusRequester),
      )
    }
    if (choices == null) {
      BasicText("Loading fonts…", style = text.copy(color = colors.mutedText), modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s))
      return@Column
    }
    LazyColumn(Modifier.heightIn(max = 320.dp).padding(vertical = 4.dp)) {
      item(key = "default") { FontItem(defaultLabel, selected == null, "font-item-default", text, colors) { onSelect(null) } }
      items(choices, key = { it }) { family ->
        FontItem(family, family.equals(selected, ignoreCase = true), "font-item-$family", text, colors) { onSelect(family) }
      }
    }
  }
}

@Composable
private fun FontItem(name: String, isSelected: Boolean, tag: String, text: TextStyle, colors: MacColors, onClick: () -> Unit) {
  BasicText(
    name,
    style = if (isSelected) text.copy(color = Color.White) else text,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier
      .testTag(tag)
      .fillMaxWidth()
      .padding(horizontal = 4.dp)
      .clip(ControlShape)
      .background(if (isSelected) colors.accent else Color.Transparent)
      .macClickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 4.dp),
  )
}
