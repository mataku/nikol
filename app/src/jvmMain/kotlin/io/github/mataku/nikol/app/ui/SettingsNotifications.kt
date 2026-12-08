package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.settings.core.NoticeSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.label
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.SoundPicker
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.MacSwitch

@Composable
internal fun NoticeRows(
  notices: NoticeSettings,
  sounds: SoundChoices?,
  soundFolder: String,
  onCommand: (Command) -> Unit,
  onRevealSounds: () -> Unit,
) {
  val colors = LocalMacColors.current
  for (kind in listOf(NoticeKind.DONE, NoticeKind.ERROR, NoticeKind.BLOCKED)) {
    val setting = notices[kind]
    val missing = setting.sound?.takeIf { sounds != null && !sounds.has(it) }
    SettingRow(
      noticeLabel(kind),
      if (missing != null) "${missing.label} is not available; no sound plays." else noticeDescription(kind),
      descriptionColor = if (missing != null) colors.warning else colors.mutedText,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SoundPicker(setting.sound, sounds, kind.name, setting.enabled, { onCommand(Command.SetNoticeSound(kind, it)) })
        MacSwitch(setting.enabled, { onCommand(Command.SetNotice(kind, it)) }, Modifier.testTag("notice-${kind.name}"))
      }
    }
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    val extensions = sounds?.extensions.orEmpty()
    BasicText(
      "Add your own sounds${if (extensions.isEmpty()) "" else " (${extensions.joinToString(", ")})"} to $soundFolder",
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.weight(1f),
    )
    MacPushButton("Show in Finder", onRevealSounds, Modifier.testTag("reveal-sounds"))
  }
}

private fun noticeLabel(kind: NoticeKind): String = when (kind) {
  NoticeKind.DONE -> "When an agent finishes"
  NoticeKind.ERROR -> "When an agent fails"
  NoticeKind.BLOCKED -> "When an agent waits for you"
}

private fun noticeDescription(kind: NoticeKind): String = when (kind) {
  NoticeKind.DONE -> "Show a notice in the window and play a sound, unless its tab is on screen and Nikol is focused"
  NoticeKind.ERROR, NoticeKind.BLOCKED -> "Show a notice in the window and play a sound"
}

/** What the Notifications page shows besides the settings: the sounds to choose from and the folder of the user's own. */
@Stable
data class NotificationInputs(val sounds: SoundChoices? = null, val soundFolder: ShownFolder = ShownFolder())

@Composable
internal fun NotificationsPane(settings: Settings, inputs: NotificationInputs, onCommand: (Command) -> Unit) {
  Section(null) {
    NoticeRows(settings.notices, inputs.sounds, inputs.soundFolder.path, onCommand, inputs.soundFolder.onReveal)
    SettingRow("Show waiting agents on the Dock icon", "Count tabs whose agent waits for your answer") {
      MacSwitch(settings.dockBadge.waitingAgents, { onCommand(Command.SetDockBadgeWaitingAgents(it)) }, Modifier.testTag("dock-badge-waiting"))
    }
    SettingRow("Show lenses' counts on the Dock icon", "Add the counts lenses show, such as unread items") {
      MacSwitch(settings.dockBadge.lenses, { onCommand(Command.SetDockBadgeLenses(it)) }, Modifier.testTag("dock-badge-lenses"))
    }
  }
}
