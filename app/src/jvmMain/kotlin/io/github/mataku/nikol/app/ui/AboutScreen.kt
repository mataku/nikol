package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.acknowledgements.Acknowledgement
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacColors

private val ICON_SIZE = 64.dp
private val ICON_MARGIN = ICON_SIZE * 100 / 1024

@Composable
fun AboutScreen(entries: List<Acknowledgement>, text: (String) -> String?, theme: Theme, icon: ImageBitmap? = null, modifier: Modifier = Modifier) {
  val colors = remember(theme) { MacColors.from(theme) }
  val expanded = remember { mutableStateSetOf<String>() }
  CompositionLocalProvider(LocalMacColors provides colors) {
    LazyColumn(modifier.background(colors.background), contentPadding = PaddingValues(start = Spacing.xxl, end = Spacing.xxl, top = Spacing.m, bottom = Spacing.grid(7))) {
      item(key = "header") { Header(icon) }
      items(entries, key = { it.name }) { entry ->
        val open = entry.name in expanded
        EntryRow(entry, open) { if (open) expanded -= entry.name else expanded += entry.name }
        if (open) LicenseTexts(entry, text)
      }
      item(key = "trademarks") { Trademarks() }
    }
  }
}

@Composable
private fun Header(icon: ImageBitmap?) {
  val colors = LocalMacColors.current
  Column(Modifier.fillMaxWidth().padding(bottom = Spacing.grid(5)), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    // The macOS icon grid leaves a transparent margin of 100 px in 1024 around the art, so without the shift the art would sit right of the text below.
    Row(Modifier.offset(x = -ICON_MARGIN), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m - ICON_MARGIN)) {
      if (icon != null) Image(icon, contentDescription = null, Modifier.size(ICON_SIZE).testTag("about-icon"))
      Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        BasicText("Nikol", style = TextStyle(color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold))
        BasicText("Copyright (c) 2026 Takuma Homma. Released under the MIT License.", style = TextStyle(color = colors.mutedText, fontSize = 12.sp))
      }
    }
    Spacer(Modifier.height(Spacing.l))
    BasicText("Acknowledgements", style = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    BasicText("Nikol is built with the following software.", style = TextStyle(color = colors.mutedText, fontSize = 12.sp))
  }
}

private const val TRADEMARKS =
  "Claude and Claude Code are trademarks of Anthropic, PBC. OpenAI and Codex are trademarks of OpenAI. " +
    "Nikol names these agents only to tell which one runs in a tab, and is not affiliated with, endorsed by, or sponsored by Anthropic or OpenAI."

@Composable
private fun Trademarks() {
  val colors = LocalMacColors.current
  Column(Modifier.fillMaxWidth().padding(top = Spacing.grid(5)), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    BasicText("Trademarks", style = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    BasicText(TRADEMARKS, style = TextStyle(color = colors.mutedText, fontSize = 12.sp), modifier = Modifier.testTag("trademarks"))
  }
}

@Composable
private fun EntryRow(entry: Acknowledgement, open: Boolean, onToggle: () -> Unit) {
  val colors = LocalMacColors.current
  Row(
    Modifier.fillMaxWidth().macClickable(onClick = onToggle).padding(vertical = Spacing.s).testTag("acknowledgement-${entry.name}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
  ) {
    BasicText(if (open) "▾" else "▸", style = TextStyle(color = colors.mutedText, fontSize = 11.sp), modifier = Modifier.width(Spacing.m))
    BasicText(entry.name, style = TextStyle(color = colors.text, fontSize = 13.sp))
    entry.version?.let { BasicText(it, style = TextStyle(color = colors.mutedText, fontSize = 12.sp)) }
    BasicText(
      entry.licenses.joinToString(", "),
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp, textAlign = TextAlign.End),
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun LicenseTexts(entry: Acknowledgement, text: (String) -> String?) {
  val colors = LocalMacColors.current
  val body = remember(entry) { entry.texts.mapNotNull(text).joinToString("\n\n") { it.trimEnd() } }
  Column(Modifier.fillMaxWidth().padding(start = Spacing.grid(5), top = Spacing.xs, bottom = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    entry.url?.let { BasicText(it, style = TextStyle(color = colors.mutedText, fontSize = 12.sp)) }
    SelectionContainer {
      BasicText(
        body,
        style = TextStyle(color = colors.text, fontSize = 11.sp, fontFamily = FontFamily.Monospace),
        modifier = Modifier.testTag("license-text-${entry.name}"),
      )
    }
  }
}
