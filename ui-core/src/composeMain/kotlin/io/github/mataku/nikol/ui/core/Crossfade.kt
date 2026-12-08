package io.github.mataku.nikol.ui.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

const val CROSSFADE_MILLIS = 300

private class FadeLayers(private val context: GraphicsContext, var key: Any) {
  var live: GraphicsLayer = context.createGraphicsLayer()

  // State rather than plain fields: the window draws only when a value read while drawing changes, so a plain field would leave the old frame on screen.
  var fading by mutableStateOf<GraphicsLayer?>(null)

  // The fade starts in a coroutine one frame later; until then the old frame must cover the new one as much as it will when the fade starts.
  var waiting by mutableStateOf(false)

  // How much of the last frame the fade starts from: all of it, unless the change came during a fade.
  var start by mutableStateOf(1f)
  var fade: Job? = null

  /** [shown] is how much of the frame fading until now is still on screen, 0 when none is. */
  fun keepLastFrame(shown: Float) {
    fading?.let(context::releaseGraphicsLayer)
    fading = live
    live = context.createGraphicsLayer()
    // During a fade the screen shows the live layer through what is left of the older one, so the live layer goes on from the share it had.
    // Starting from all of it would jump to the frame the fade had not reached yet, which a click back in the catalog's Dark and Light control shows.
    start = 1f - shown
    waiting = true
  }

  fun dropLastFrame() {
    val old = fading ?: return
    fading = null
    context.releaseGraphicsLayer(old)
  }

  fun release() {
    dropLastFrame()
    context.releaseGraphicsLayer(live)
  }
}

// Not an animation of the colors themselves: the terminal's colors go through libghostty-vt, so each step would read every row again.
// Fading the last frame's recording changes only a layer's alpha: during the fade nothing recomposes and no terminal is read, only the draw phase runs.
@Composable
fun Modifier.crossfadeOnChange(key: Any): Modifier {
  val context = LocalGraphicsContext.current
  val layers = remember(context) { FadeLayers(context, key) }
  val alpha = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  DisposableEffect(layers) { onDispose { layers.release() } }
  // In SideEffect rather than LaunchedEffect: it runs before the frame that draws the new content, so the live layer still holds the old one.
  SideEffect {
    if (layers.key != key) {
      layers.key = key
      layers.keepLastFrame(
        when {
          layers.fading == null -> 0f
          layers.waiting -> layers.start
          else -> alpha.value
        },
      )
      layers.fade?.cancel()
      layers.fade = scope.launch {
        alpha.snapTo(layers.start)
        layers.waiting = false
        alpha.animateTo(0f, tween(CROSSFADE_MILLIS))
        layers.dropLastFrame()
      }
    }
  }
  return drawWithContent {
    layers.live.record { this@drawWithContent.drawContent() }
    drawLayer(layers.live)
    val old = layers.fading ?: return@drawWithContent
    val fadingAlpha = alpha.value
    old.alpha = if (layers.waiting) layers.start else fadingAlpha
    drawLayer(old)
  }
}
