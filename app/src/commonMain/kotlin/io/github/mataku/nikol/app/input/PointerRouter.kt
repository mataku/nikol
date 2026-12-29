package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.terminal.runtime.engine.Autoscroll
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import io.github.mataku.nikol.terminal.runtime.engine.MouseAction
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton

interface PointerTarget {
  val isMouseTracking: Boolean
  val autoscroll: Autoscroll

  fun mouse(action: MouseAction, button: MouseButton?, mods: Int, at: GridPoint, anyButtonPressed: Boolean = false): Boolean

  fun wheel(rows: Int, at: GridPoint, mods: Int)

  fun selectPress(at: GridPoint, timeNanos: Long)

  fun selectDrag(at: GridPoint)

  fun selectRelease(at: GridPoint)

  fun selectAutoscroll(at: GridPoint)
}

class PointerRouter(private val target: PointerTarget, private val onSelectionFinished: () -> Unit = {}) {
  private val wheel = WheelRows()
  private var selecting = false
  private var reporting: MouseButton? = null
  private var last = GridPoint(0, 0, 0.0, 0.0)

  val needsAutoscroll: Boolean get() = selecting && target.autoscroll != Autoscroll.NONE

  /** A button is held for a selection or a program, so the press that started it owns the gesture until release. */
  val busy: Boolean get() = selecting || reporting != null

  fun press(button: MouseButton?, at: GridPoint, mods: Int, timeNanos: Long) {
    if (button == null || selecting || reporting != null) return
    last = at
    if (target.isMouseTracking && mods and KeyMods.SHIFT == 0) {
      reporting = button
      target.mouse(MouseAction.PRESS, button, mods, at)
    } else if (button == MouseButton.LEFT) {
      selecting = true
      target.selectPress(at, timeNanos)
    }
  }

  fun move(at: GridPoint, mods: Int, crossingEdge: Boolean = false) {
    val held = reporting
    when {
      held != null -> {
        last = at
        target.mouse(MouseAction.MOTION, held, mods, at, anyButtonPressed = true)
      }

      selecting -> {
        last = at
        target.selectDrag(at)
      }

      !crossingEdge && target.isMouseTracking -> target.mouse(MouseAction.MOTION, null, mods, at)
    }
  }

  fun release(button: MouseButton?, at: GridPoint, mods: Int) {
    val held = reporting
    if (held != null) {
      if (held != button) return
      reporting = null
      target.mouse(MouseAction.RELEASE, held, mods, at)
    } else if (selecting && button == MouseButton.LEFT) {
      selecting = false
      target.selectRelease(at)
      onSelectionFinished()
    }
  }

  fun cancel() {
    reporting?.let { target.mouse(MouseAction.RELEASE, it, 0, last) }
    reporting = null
    if (selecting) {
      selecting = false
      target.selectRelease(last)
    }
  }

  fun autoscrollTick() {
    if (needsAutoscroll) target.selectAutoscroll(last)
  }

  fun scroll(delta: Float, at: GridPoint, mods: Int) {
    val rows = wheel.rows(delta)
    if (rows != 0) target.wheel(rows, at, mods)
  }
}
