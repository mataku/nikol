package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macTap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.LensNotice
import io.github.mataku.nikol.app.state.Notice
import io.github.mataku.nikol.app.state.line
import io.github.mataku.nikol.app.state.reason
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import kotlinx.coroutines.delay

const val NOTICE_MILLIS = 3000L

// Taps go through pointerInput rather than clickable: clickable is focusable, and a notice for the tab on screen would keep typing away from its terminal.

@Composable
fun NoticeStack(notices: List<Notice>, lensNotices: List<LensNotice>, windowFocused: Boolean, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s), horizontalAlignment = Alignment.End) {
    for (notice in notices) {
      key("agent", notice.id) {
        DismissAfterAWhile(windowFocused) { onCommand(Command.DismissNotice(notice.id)) }
        NoticeCard(
          "notice-${notice.id.value}",
          notice.agent,
          notice.line,
          markColor(notice.kind, theme),
          theme,
          detail = notice.reason,
          onOpen = { onCommand(Command.OpenNotice(notice.id)) },
          onClose = { onCommand(Command.DismissNotice(notice.id)) },
        )
      }
    }
    for (notice in lensNotices) {
      key("lens", notice.id) {
        DismissAfterAWhile(windowFocused) { onCommand(Command.DismissLensNotice(notice.id)) }
        NoticeCard(
          "lens-notice-${notice.id.value}",
          notice.lens,
          notice.text,
          mark = null,
          theme,
          label = "lens",
          onOpen = { onCommand(Command.DismissLensNotice(notice.id)) },
          onClose = { onCommand(Command.DismissLensNotice(notice.id)) },
        )
      }
    }
  }
}

// Counted only while the window has focus, so that a notice that came while another app was in front is still there on return.
@Composable
private fun DismissAfterAWhile(windowFocused: Boolean, dismiss: () -> Unit) {
  if (windowFocused) {
    LaunchedEffect(Unit) {
      delay(NOTICE_MILLIS)
      dismiss()
    }
  }
}

@Composable
private fun NoticeCard(
  tag: String,
  title: String,
  line: String,
  mark: Int?,
  theme: Theme,
  label: String? = null,
  detail: String? = null,
  onOpen: () -> Unit,
  onClose: () -> Unit,
) {
  val foreground = Color(opaque(theme.foreground))
  val muted = foreground.copy(alpha = 0.6f)
  val type = LocalInterfaceText.current
  Row(
    Modifier
      .testTag(tag)
      .width(280.dp)
      .shadow(12.dp, Corners.surfaceShape, clip = false)
      .background(Color(opaque(theme.chrome)), Corners.surfaceShape)
      .border(0.5.dp, foreground.copy(alpha = 0.18f), Corners.surfaceShape)
      .macTap(onOpen)
      .padding(start = Spacing.m, end = Spacing.xs, top = Spacing.s, bottom = Spacing.s),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
  ) {
    mark?.let { Box(Modifier.size(Spacing.s).background(Color(opaque(it)), CircleShape)) }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        BasicText(
          title,
          style = type.style(type.type.body, foreground, FontWeight.SemiBold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        // A label of nikol's own that a lens cannot leave out, so that a lens named after an agent does not pass for one.
        label?.let {
          BasicText(
            it,
            style = type.style(type.type.note, muted),
            maxLines = 1,
            modifier = Modifier
              .testTag(tag.replace("notice-", "notice-label-"))
              .border(0.5.dp, muted, Corners.controlShape)
              .padding(horizontal = Spacing.xs),
          )
        }
      }
      BasicText(
        line,
        style = type.style(type.type.small, muted),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      detail?.let {
        BasicText(
          it,
          style = type.style(type.type.small, muted),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag(tag.replace("notice-", "notice-detail-")),
        )
      }
    }
    BasicText(
      "×",
      style = type.style(type.type.close, muted),
      modifier = Modifier
        .testTag(tag.replace("notice-", "notice-close-"))
        .macTap(onClose)
        .padding(horizontal = Spacing.s, vertical = Spacing.xs),
    )
  }
}

private fun markColor(kind: NoticeKind, theme: Theme): Int = when (kind) {
  NoticeKind.DONE -> theme.agentMarks.unread
  NoticeKind.ERROR -> theme.agentMarks.error
  NoticeKind.BLOCKED -> theme.agentMarks.blocked
}
