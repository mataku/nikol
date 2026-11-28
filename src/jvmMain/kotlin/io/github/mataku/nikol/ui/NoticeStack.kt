package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.notice.NoticeKind
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Notice
import io.github.mataku.nikol.terminal.Theme
import kotlinx.coroutines.delay

const val NOTICE_MILLIS = 3000L

// Taps go through pointerInput rather than clickable: clickable is focusable, and a notice for the tab on screen would keep typing away from its terminal.
private val NOTICE_SHAPE = RoundedCornerShape(8.dp)

@Composable
fun NoticeStack(notices: List<Notice>, windowFocused: Boolean, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
    for (notice in notices) {
      key(notice.id) {
        // Counted only while the window has focus, so that a notice that came while another app was in front is still there on return.
        if (windowFocused) {
          LaunchedEffect(Unit) {
            delay(NOTICE_MILLIS)
            onCommand(Command.DismissNotice(notice.id))
          }
        }
        NoticeCard(notice, theme, onCommand)
      }
    }
  }
}

@Composable
private fun NoticeCard(notice: Notice, theme: Theme, onCommand: (Command) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val muted = foreground.copy(alpha = 0.6f)
  Row(
    Modifier
      .testTag("notice-${notice.id.value}")
      .width(280.dp)
      .shadow(10.dp, NOTICE_SHAPE, clip = false)
      .background(Color(opaque(theme.chrome)), NOTICE_SHAPE)
      .border(0.5.dp, foreground.copy(alpha = 0.18f), NOTICE_SHAPE)
      .pointerInput(notice.id) { detectTapGestures { onCommand(Command.OpenNotice(notice.id)) } }
      .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(Modifier.size(8.dp).background(Color(opaque(markColor(notice.kind, theme))), CircleShape))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      BasicText(
        notice.agent,
        style = TextStyle(color = foreground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      BasicText(
        "${verb(notice.kind)} in ${notice.workspace}",
        style = TextStyle(color = muted, fontSize = 12.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    BasicText(
      "×",
      style = TextStyle(color = muted, fontSize = 15.sp),
      modifier = Modifier
        .testTag("notice-close-${notice.id.value}")
        .pointerInput(notice.id) { detectTapGestures { onCommand(Command.DismissNotice(notice.id)) } }
        .padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

private fun verb(kind: NoticeKind): String = when (kind) {
  NoticeKind.DONE -> "Done"
  NoticeKind.ERROR -> "Failed"
  NoticeKind.BLOCKED -> "Waiting for you"
}

private fun markColor(kind: NoticeKind, theme: Theme): Int = when (kind) {
  NoticeKind.DONE -> theme.agentMarks.unread
  NoticeKind.ERROR -> theme.agentMarks.error
  NoticeKind.BLOCKED -> theme.agentMarks.blocked
}
