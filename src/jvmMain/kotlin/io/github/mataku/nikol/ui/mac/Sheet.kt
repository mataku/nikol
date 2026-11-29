package io.github.mataku.nikol.ui.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.ui.Corners
import io.github.mataku.nikol.ui.Spacing

/**
 * A form over the window it belongs to, as the system's sheets are: the window behind is dimmed and takes no clicks, and Escape cancels.
 * A click outside does not close it, so that a half-filled form is not lost to a stray click.
 */
@Composable
fun Sheet(title: String, onCancel: () -> Unit, tag: String = "sheet", content: @Composable ColumnScope.() -> Unit) {
  val colors = LocalMacColors.current
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  Box(
    Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.35f))
      .pointerInput(Unit) { detectTapGestures { } }
      .onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
          onCancel()
          true
        } else {
          false
        }
      }
      .focusRequester(focus)
      .focusable(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      Modifier
        .testTag(tag)
        .padding(top = Spacing.xxl)
        .width(SHEET_WIDTH)
        .shadow(16.dp, Corners.surfaceShape, clip = false)
        .clip(Corners.surfaceShape)
        .background(colors.popupFill())
        .border(0.5.dp, colors.border, Corners.surfaceShape)
        .padding(Spacing.l),
      verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
      BasicText(title, style = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
      content()
    }
  }
}

private val SHEET_WIDTH = 460.dp
