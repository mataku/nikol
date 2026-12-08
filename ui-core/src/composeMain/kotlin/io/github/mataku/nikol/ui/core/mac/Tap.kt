package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement

/**
 * Runs [onTap] when the element is tapped, always the [onTap] of the latest composition.
 * Unlike [macClickable] it takes no focus, so a tap on the terminal's chrome leaves the keyboard with the terminal.
 */
fun Modifier.macTap(onTap: () -> Unit): Modifier = this then MacTapElement(onTap)

/** Takes taps so that they do not reach what lies under the element, such as a scrim that closes a popup. */
fun Modifier.blocksTaps(): Modifier = this then MacTapElement {}

private class MacTapElement(private val onTap: () -> Unit) : ModifierNodeElement<MacTapNode>() {
  override fun create() = MacTapNode(onTap)

  override fun update(node: MacTapNode) {
    node.onTap = onTap
  }

  override fun equals(other: Any?) = other is MacTapElement && other.onTap === onTap

  override fun hashCode() = onTap.hashCode()
}

// The handler reads onTap when a tap ends rather than capturing it, so a new lambda needs no restart of the gesture, as pointerInput's key would.
private class MacTapNode(var onTap: () -> Unit) : DelegatingNode() {
  init {
    delegate(SuspendingPointerInputModifierNode { detectTapGestures { onTap() } })
  }
}
