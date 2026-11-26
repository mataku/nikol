package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.FONT_SIZES
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.FontFamilyPicker
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacPushButton
import io.github.mataku.nikol.ui.mac.MacSlider
import io.github.mataku.nikol.ui.mac.MacSwitch

@Composable
fun SettingsScreen(
  settings: Settings,
  load: SettingsLoad,
  families: List<String>?,
  usedFamily: String,
  settingsPath: String,
  theme: Theme,
  onCommand: (Command) -> Unit,
  onReveal: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = remember(theme) { MacColors.from(theme) }
  CompositionLocalProvider(LocalMacColors provides colors) {
    Column(
      modifier
        .background(colors.background)
        .verticalScroll(rememberScrollState())
        .padding(start = 32.dp, end = 32.dp, top = 12.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
      loadWarning(load)?.let { LoadBanner(it, onReveal) }
      BasicText("Settings", style = TextStyle(color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold))
      Section("Terminal") {
        val requested = settings.fontFamily
        val missing = requested != null && !requested.equals(usedFamily, ignoreCase = true)
        SettingRow(
          "Font",
          if (missing) "$requested is not installed; using $usedFamily." else "Font used in the terminal",
          descriptionColor = if (missing) colors.warning else colors.mutedText,
        ) {
          FontFamilyPicker(requested, families, "Default ($DEFAULT_FONT_FAMILY)", onSelect = { onCommand(Command.SetFontFamily(it)) })
        }
        SettingRow("Font size") {
          FontSizeSlider(settings.fontSize) { onCommand(Command.SetFontSize(it)) }
        }
      }
      Section("Selection") {
        SettingRow("Copy on select", "Copy selected text to the clipboard automatically") {
          MacSwitch(settings.copyOnSelect, { onCommand(Command.SetCopyOnSelect(it)) }, Modifier.testTag("copy-on-select"))
        }
      }
      Section("Startup") {
        SettingRow("Restore workspaces on launch", "Reopen workspaces and tabs, and resume Claude Code and Codex sessions") {
          MacSwitch(settings.restoreWorkspaces, { onCommand(Command.SetRestoreWorkspaces(it)) }, Modifier.testTag("restore-workspaces"))
        }
      }
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(
          "Settings are stored in $settingsPath",
          style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
          maxLines = 1,
          overflow = TextOverflow.MiddleEllipsis,
          modifier = Modifier.weight(1f),
        )
        MacPushButton("Show in Finder", onReveal)
      }
    }
  }
}

private fun loadWarning(load: SettingsLoad): String? = when (load) {
  SettingsLoad.OK -> null
  SettingsLoad.PARTIAL -> "Some values in settings.json could not be used and were reset to their defaults. The file is kept as settings.json.bak when settings are next saved."
  SettingsLoad.UNREADABLE -> "settings.json could not be read, so the defaults are in use and changes are not saved."
}

@Composable
private fun LoadBanner(message: String, onReveal: () -> Unit) {
  val colors = LocalMacColors.current
  Row(
    Modifier.fillMaxWidth().background(colors.warning.copy(alpha = 0.15f), RoundedCornerShape(6.dp)).padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    BasicText(message, style = TextStyle(color = colors.text, fontSize = 13.sp), modifier = Modifier.weight(1f))
    MacPushButton("Show in Finder", onReveal)
  }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    BasicText(title, style = TextStyle(color = LocalMacColors.current.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    content()
  }
}

@Composable
private fun SettingRow(
  label: String,
  description: String? = null,
  descriptionColor: Color = LocalMacColors.current.mutedText,
  control: @Composable () -> Unit,
) {
  val colors = LocalMacColors.current
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp))
      if (description != null) BasicText(description, style = TextStyle(color = descriptionColor, fontSize = 12.sp))
    }
    control()
  }
}

@Composable
private fun FontSizeSlider(size: Int, onChange: (Int) -> Unit) {
  val colors = LocalMacColors.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 11.sp))
    MacSlider(size, FONT_SIZES, onChange, Modifier.testTag("font-size-slider"))
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 17.sp))
    BasicText(
      size.toString(),
      style = TextStyle(color = colors.text, fontSize = 13.sp, textAlign = TextAlign.End),
      modifier = Modifier.width(28.dp).testTag("font-size-value"),
    )
  }
}
