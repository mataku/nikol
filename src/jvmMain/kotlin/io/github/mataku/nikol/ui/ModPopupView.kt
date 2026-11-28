package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.input.PopupKey
import io.github.mataku.nikol.input.popupKey
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.ModPopup
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val POPUP_TOP = 40.dp
private val POPUP_MARGIN = 24.dp

// The frame shows before the mod has drawn, so that a key press is seen to have done something.
// Clicks outside are left to what lies under them, so that a click on a sidebar row also does what it would have done.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ModPopupView(
  id: String,
  panel: ModPanel?,
  theme: Theme,
  keys: KeyMap,
  onCommand: (Command) -> Unit,
  onClick: (String) -> Unit,
  onKey: (JsonObject) -> Unit,
  onBounds: (Rect?) -> Unit,
  topInset: Dp,
) {
  val colors = ModColors(theme)
  val type = LocalInterfaceText.current
  val body = type.style(type.type.body, colors.of("fg"))
  val size = panel?.popup ?: ModPopup()
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(id) { focusRequester.requestFocus() }
  BoxWithConstraints(Modifier.fillMaxSize().padding(top = topInset + POPUP_TOP), contentAlignment = Alignment.TopCenter) {
    val width = minOf(size.width.dp, maxWidth - POPUP_MARGIN * 2)
    val maxHeight = (maxHeight + topInset + POPUP_TOP) * size.maxHeight.toFloat()
    Column(
      Modifier
        .width(width)
        .heightIn(max = maxHeight)
        .onGloballyPositioned { onBounds(it.boundsInRoot()) }
        .background(colors.background, RoundedCornerShape(10.dp))
        .border(1.dp, colors.of("fg").copy(alpha = 0.18f), RoundedCornerShape(10.dp))
        .padding(1.dp)
        .focusRequester(focusRequester)
        .focusable()
        .testTag("mod-popup")
        .onPreviewKeyEvent { event ->
          val chord = event.chord() ?: return@onPreviewKeyEvent false
          when (val routed = popupKey(keys, id, chord)) {
            is PopupKey.Run -> routed.commands.forEach(onCommand)
            is PopupKey.ToMod -> onKey(
              JsonObject(
                mapOf(
                  "key" to JsonPrimitive(chord.key),
                  "shift" to JsonPrimitive(chord.shift),
                  "cmd" to JsonPrimitive(chord.cmd),
                  "alt" to JsonPrimitive(chord.alt),
                  "ctrl" to JsonPrimitive(chord.ctrl),
                ),
              ),
            )
          }
          true
        },
    ) {
      panel?.tree?.let { NodeView(it, colors, body, onClick, Modifier.weight(1f, fill = false).then(stacked(it))) }
      panel?.error?.let { error ->
        BasicText(
          error,
          style = body.copy(color = colors.of("status.blocked"), fontSize = type.type.note.sp),
          maxLines = 8,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.fillMaxWidth().background(colors.of("fg").copy(alpha = 0.06f)).padding(horizontal = 14.dp, vertical = 8.dp),
        )
      }
      if (panel?.tree == null && panel?.error == null) Box(Modifier.fillMaxWidth().padding(14.dp)) {
        BasicText(panel?.name ?: id, style = body.copy(color = colors.of("dim")), maxLines = 1)
      }
    }
  }
  DisposableEffect(Unit) { onDispose { onBounds(null) } }
}
