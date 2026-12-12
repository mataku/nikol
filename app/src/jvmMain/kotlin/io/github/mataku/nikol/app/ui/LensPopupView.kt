package io.github.mataku.nikol.app.ui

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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.PopupField
import io.github.mataku.nikol.app.input.PopupKey
import io.github.mataku.nikol.app.input.popupKey
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.core.LensPopup
import io.github.mataku.nikol.lens.runtime.ui.LensColors
import io.github.mataku.nikol.lens.runtime.ui.LensTextFieldHost
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTextField
import io.github.mataku.nikol.lens.runtime.ui.NodeView
import io.github.mataku.nikol.lens.runtime.ui.SharedSpinSteps
import io.github.mataku.nikol.lens.runtime.ui.stacked
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal val POPUP_TOP = 40.dp
internal val POPUP_MARGIN = Spacing.xl

// The frame shows before the lens has drawn, so that a key press is seen to have done something.
// Clicks outside are left to what lies under them, so that a click on a sidebar row also does what it would have done.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LensPopupView(
  id: String,
  panel: LensPanel?,
  theme: Theme,
  keys: KeyMap,
  onCommand: (Command) -> Unit,
  onClick: (String) -> Unit,
  onKey: (JsonObject) -> Unit,
  onChange: (id: String, text: String) -> Unit,
  onBounds: (Rect?) -> Unit,
  topInset: Dp,
) {
  val colors = remember(theme) { LensColors(theme) }
  val type = LocalInterfaceText.current
  val body = type.style(type.type.body, colors.of("fg"))
  val size = panel?.popup ?: LensPopup()
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(id) { focusRequester.requestFocus() }
  var fieldFocused by remember { mutableStateOf(false) }
  var fieldComposing by remember { mutableStateOf(false) }
  val change by rememberUpdatedState(onChange)
  val field = remember {
    LensTextFieldHost(submit = { _, _, _ -> }, cancel = {}, focused = { _, focused -> fieldFocused = focused }, change = { field, text -> change(field, text) }, composing = { fieldComposing = it })
  }
  BoxWithConstraints(Modifier.fillMaxSize().padding(top = topInset + POPUP_TOP), contentAlignment = Alignment.TopCenter) {
    val width = minOf(size.width.dp, maxWidth - POPUP_MARGIN * 2)
    val maxHeight = (maxHeight + topInset + POPUP_TOP) * size.maxHeight.toFloat()
    Column(
      Modifier
        .width(width)
        .heightIn(max = maxHeight)
        .onGloballyPositioned { onBounds(it.boundsInRoot()) }
        .background(colors.background, Corners.surfaceShape)
        .border(1.dp, colors.of("fg").copy(alpha = 0.18f), Corners.surfaceShape)
        // The width of the border above, so that the content does not draw over it.
        .padding(@Suppress("SpacingLiteral") 1.dp)
        .focusRequester(focusRequester)
        .focusable()
        .testTag("lens-popup")
        .onPreviewKeyEvent { event ->
          val chord = event.chord() ?: return@onPreviewKeyEvent false
          val state = when {
            !fieldFocused -> PopupField.NONE
            fieldComposing -> PopupField.COMPOSING
            else -> PopupField.FOCUSED
          }
          when (val routed = popupKey(keys, id, chord, state)) {
            PopupKey.ToField -> return@onPreviewKeyEvent false
            is PopupKey.Run -> routed.commands.forEach(onCommand)
            is PopupKey.ToLens -> onKey(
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
      CompositionLocalProvider(LocalLensTextField provides field) {
        panel?.tree?.let { tree -> SharedSpinSteps(tree) { NodeView(tree, colors, body, onClick, Modifier.weight(1f, fill = false).then(stacked(tree))) } }
      }
      panel?.error?.let { error ->
        BasicText(
          error,
          style = body.copy(color = colors.of("status.blocked"), fontSize = type.type.note.sp),
          maxLines = 8,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.fillMaxWidth().background(colors.of("fg").copy(alpha = 0.06f)).padding(horizontal = Spacing.l, vertical = Spacing.s),
        )
      }
      if (panel?.tree == null && panel?.error == null) Box(Modifier.fillMaxWidth().padding(Spacing.l)) {
        BasicText(panel?.name ?: id, style = body.copy(color = colors.of("dim")), maxLines = 1)
      }
    }
  }
  DisposableEffect(Unit) { onDispose { onBounds(null) } }
}
