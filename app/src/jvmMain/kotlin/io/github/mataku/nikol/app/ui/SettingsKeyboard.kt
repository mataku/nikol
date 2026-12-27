package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.Recorded
import io.github.mataku.nikol.app.input.recordKey
import io.github.mataku.nikol.settings.core.sound.label
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacShortcutRecorder

/** Names the folder Nikol reads the user's actions from, and says what an action may do, since nothing else on screen shows that Nikol runs these files. */
@Composable
internal fun ActionRows(folder: ShownFolder) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(
      "Nikol reads each JavaScript file in ${folder.path}, and each folder there with a main.js, as an action, and runs it only when you press its key below or choose it in the shortcut list. " +
        "An action may run any program on this Mac, as a script of yours does.",
      style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 12.sp),
      modifier = Modifier.weight(1f).testTag("actions-note"),
    )
    MacPushButton("Show in Finder", folder.onReveal, Modifier.testTag("reveal-actions"))
  }
}

@Composable
internal fun ShortcutRows(keys: KeyMap, onCommand: (Command) -> Unit) {
  val colors = LocalMacColors.current
  var recording by remember { mutableStateOf<KeyAction?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    for (row in keys.rows) {
      val action = row.action
      val isRecording = recording == action
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
          BasicText(row.description, style = TextStyle(color = colors.text, fontSize = 13.sp))
          val note = if (isRecording) notice else row.problem
          if (note != null) BasicText(note, style = TextStyle(color = colors.warning, fontSize = 12.sp))
        }
        // A key refused in settings.json leaves the shortcut on its default, and the link is the only way to take that entry out.
        if ((row.changed || row.problem != null) && !row.fixed && !isRecording) {
          BasicText(
            if (action is KeyAction.Popup || action is KeyAction.Action) "Remove" else "Default",
            style = TextStyle(color = colors.accent, fontSize = 12.sp),
            modifier = Modifier.macClickable { onCommand(Command.ResetKey(action)) }.testTag("shortcut-reset-${row.description}"),
          )
        }
        MacShortcutRecorder(
          row.label,
          recording = isRecording,
          enabled = !row.fixed,
          onStartRecording = {
            recording = action
            notice = "Type the new key; Esc cancels, Delete removes it"
          },
          onKey = onKey@{ event ->
            val chord = event.chord() ?: return@onKey true
            when (val recorded = recordKey(keys, action, chord)) {
              Recorded.Cancel -> recording = null
              Recorded.Clear -> {
                onCommand(Command.SetKey(action, null))
                recording = null
              }
              is Recorded.Wait -> notice = recorded.reason
              is Recorded.Set -> {
                onCommand(Command.SetKey(action, recorded.chord))
                recording = null
              }
            }
            true
          },
          onCancel = { if (recording == action) recording = null },
          modifier = Modifier.testTag("shortcut-${row.description}"),
        )
      }
    }
  }
}
