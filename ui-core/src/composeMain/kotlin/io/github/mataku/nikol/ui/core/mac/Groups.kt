package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.Spacing

/** A rounded box around the rows of one part of a settings page, as the system's settings group theirs; without [outlined] its fill alone sets it apart, as in a form of macOS 26. */
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, outlined: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
  val colors = LocalMacColors.current
  Column(
    modifier
      .fillMaxWidth()
      .clip(Corners.surfaceShape)
      .background(colors.text.copy(alpha = 0.04f))
      .then(if (outlined) Modifier.border(0.5.dp, colors.border, Corners.surfaceShape) else Modifier)
      .padding(horizontal = Spacing.m, vertical = Spacing.m),
    verticalArrangement = Arrangement.spacedBy(Spacing.m),
    content = content,
  )
}

/** A line between rows of a [SettingsGroup]. */
@Composable
fun GroupDivider() {
  val colors = LocalMacColors.current
  Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.border))
}
