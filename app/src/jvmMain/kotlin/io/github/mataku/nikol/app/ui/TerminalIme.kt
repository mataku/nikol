@file:OptIn(ExperimentalComposeUiApi::class)

package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.TextEditingScope
import androidx.compose.ui.text.input.TextEditorState
import androidx.compose.ui.text.input.TextFieldValue
import io.github.mataku.nikol.app.view.Composition
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

fun Modifier.terminalIme(composition: Composition, cursorRect: () -> Rect): Modifier =
  this then TerminalImeElement(composition, cursorRect)

private data class TerminalImeElement(
  val composition: Composition,
  val cursorRect: () -> Rect,
) : ModifierNodeElement<TerminalImeNode>() {
  override fun create() = TerminalImeNode(composition, cursorRect)

  override fun update(node: TerminalImeNode) = node.update(composition, cursorRect)
}

private class TerminalImeNode(
  private var composition: Composition,
  private var cursorRect: () -> Rect,
) : Modifier.Node(),
  PlatformTextInputModifierNode,
  FocusEventModifierNode,
  GlobalPositionAwareModifierNode {
  private var session: Job? = null
  private var request: TerminalImeRequest? = null
  private var coordinates: LayoutCoordinates? = null
  private var focused = false

  fun update(newComposition: Composition, newCursorRect: () -> Rect) {
    cursorRect = newCursorRect
    if (newComposition === composition) return
    stop()
    composition = newComposition
    if (focused) startSession()
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    this.coordinates = coordinates
  }

  override fun onFocusEvent(focusState: FocusState) {
    if (focusState.isFocused == focused) return
    focused = focusState.isFocused
    if (focused) startSession() else stop()
  }

  override fun onDetach() {
    stop()
    focused = false
    coordinates = null
  }

  private fun startSession() {
    val started = TerminalImeRequest(composition, ::cursorInRoot).also { request = it }
    session = coroutineScope.launch {
      establishTextInputSession { startInputMethod(started) }
    }
  }

  private fun stop() {
    session?.cancel()
    session = null
    composition.finish()
    request?.sync()
    request = null
  }

  private fun cursorInRoot(): Rect? =
    coordinates?.takeIf { it.isAttached }?.let { cursorRect().translate(it.positionInRoot()) }
}

private class TerminalImeRequest(
  private val ime: Composition,
  cursorInRoot: () -> Rect?,
) : PlatformTextInputMethodRequest {
  // Compose watches this through snapshotFlow to end the platform composition after a commit, so a plain read of
  // Composition.text would let the platform commit the same text a second time.
  private var composing by mutableStateOf(ime.text)

  fun sync() {
    composing = ime.text
  }

  // Holds only the composing text. The selection must sit at its end, or Compose ends the composition by itself.
  override val state: TextEditorState = object : TextEditorState, CharSequence {
    override val text: String get() = composing
    override val selection: TextRange get() = TextRange(text.length)
    override val composition: TextRange? get() = if (text.isEmpty()) null else TextRange(0, text.length)
    override val length: Int get() = text.length

    override fun get(index: Int): Char = text[index]

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)

    override fun toString(): String = text
  }

  override val value: () -> TextFieldValue = { TextFieldValue(composing, TextRange(composing.length)) }
  override val imeOptions: ImeOptions = ImeOptions.Default
  override val onEditCommand: (List<EditCommand>) -> Unit = {}
  override val onImeAction: ((ImeAction) -> Unit)? = null
  override val textLayoutResult: () -> TextLayoutResult? = { null }
  override val focusedRectInRoot: () -> Rect? = cursorInRoot
  override val textFieldRectInRoot: () -> Rect? = { null }
  override val textClippingRectInRoot: () -> Rect? = { null }
  override val unclippedTextOffsetInRoot: () -> Offset? = { null }
  override val editText: (block: TextEditingScope.() -> Unit) -> Unit = { block ->
    Snapshot.withMutableSnapshot {
      TerminalEditingScope(ime).block()
      sync()
    }
  }
}

private class TerminalEditingScope(private val composition: Composition) : TextEditingScope {
  override fun commitText(text: CharSequence, newCursorPosition: Int) = composition.commit(text.toString())

  override fun setComposingText(text: CharSequence, newCursorPosition: Int) = composition.compose(text.toString())

  override fun finishComposingText() = composition.finish()

  override fun deleteSurroundingTextInCodePoints(lengthBeforeCursor: Int, lengthAfterCursor: Int) = Unit

  override fun setSelection(start: Int, end: Int) = Unit

  override fun setComposingRegion(start: Int, end: Int) = Unit
}
