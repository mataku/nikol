package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.FONT_SIZES
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.ui.core.DEFAULT_FONT_FAMILY
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.FontFamilyPicker
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.MacSwitch

@Composable
internal fun GeneralPane(
  settings: Settings,
  families: List<String>?,
  usedFamily: String,
  settingsPath: String,
  onCommand: (Command) -> Unit,
  onReveal: () -> Unit,
) {
  val colors = LocalMacColors.current
  Section("Terminal") { TerminalRows(settings, families, usedFamily, onCommand) }
  Section("Startup") {
    SettingRow("Restore workspaces on launch", "Reopen workspaces and tabs, and resume Claude Code and Codex sessions") {
      MacSwitch(settings.restoreWorkspaces, { onCommand(Command.SetRestoreWorkspaces(it)) }, Modifier.testTag("restore-workspaces"))
    }
    SettingRow(
      "Keep programs running after Quit",
      if (settings.restoreWorkspaces) {
        "Programs in the tabs go on while Nikol is closed, and their tabs connect to them at the next launch. Hold Option in the Nikol menu to quit the other way"
      } else {
        "Needs Restore workspaces on launch: without it no tab would come back to the programs"
      },
    ) {
      MacSwitch(settings.keepsProgramsOnQuit, { if (settings.restoreWorkspaces) onCommand(Command.SetKeepProgramsOnQuit(it)) }, Modifier.testTag("keep-programs-on-quit"))
    }
  }
  Section("Selection") {
    SettingRow("Copy on select", "Copy selected text to the clipboard automatically") {
      MacSwitch(settings.copyOnSelect, { onCommand(Command.SetCopyOnSelect(it)) }, Modifier.testTag("copy-on-select"))
    }
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(
      "Settings are stored in $settingsPath",
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.weight(1f),
    )
    MacPushButton("Show in Finder", onReveal, Modifier.testTag("reveal-settings"))
  }
}

@Composable
private fun TerminalRows(settings: Settings, families: List<String>?, usedFamily: String, onCommand: (Command) -> Unit) {
  val colors = LocalMacColors.current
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
    FontSizeSlider(settings.fontSize, FONT_SIZES, "font-size") { onCommand(Command.SetFontSize(it)) }
  }
}
