package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.INTERFACE_LETTER_SPACINGS
import io.github.mataku.nikol.settings.core.sound.label
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacSlider

@Composable
internal fun Section(title: String?, grouped: Boolean = true, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    if (title != null) BasicText(title, style = TextStyle(color = LocalMacColors.current.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    if (grouped) SettingsGroup { content() } else content()
  }
}

@Composable
internal fun SettingRow(
  label: String,
  description: String? = null,
  descriptionColor: Color = LocalMacColors.current.mutedText,
  control: @Composable () -> Unit,
) {
  val colors = LocalMacColors.current
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp))
      if (description != null) BasicText(description, style = TextStyle(color = descriptionColor, fontSize = 12.sp))
    }
    control()
  }
}

@Composable
internal fun LetterSpacingSlider(percent: Int, onChange: (Int) -> Unit) {
  val colors = LocalMacColors.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    BasicText("AB", style = TextStyle(color = colors.mutedText, fontSize = 11.sp, letterSpacing = (-0.05).em))
    MacSlider(percent, INTERFACE_LETTER_SPACINGS, onChange, Modifier.testTag("interface-letter-spacing-slider"))
    BasicText("AB", style = TextStyle(color = colors.mutedText, fontSize = 11.sp, letterSpacing = 0.2.em))
    BasicText(
      "$percent%",
      style = TextStyle(color = colors.text, fontSize = 13.sp, textAlign = TextAlign.End),
      modifier = Modifier.width(36.dp).testTag("interface-letter-spacing-value"),
    )
  }
}

@Composable
internal fun FontSizeSlider(size: Int, range: IntRange, tag: String, onChange: (Int) -> Unit) {
  val colors = LocalMacColors.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 11.sp))
    MacSlider(size, range, onChange, Modifier.testTag("$tag-slider"))
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 17.sp))
    BasicText(
      size.toString(),
      style = TextStyle(color = colors.text, fontSize = 13.sp, textAlign = TextAlign.End),
      modifier = Modifier.width(28.dp).testTag("$tag-value"),
    )
  }
}

/** A folder the settings name by its [path], with a button that shows it in Finder. */
@Stable
data class ShownFolder(val path: String = "", val onReveal: () -> Unit = {})
