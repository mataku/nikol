package io.github.mataku.nikol.lens.runtime.ui.golden

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.RoborazziOptions
import io.github.takahirom.roborazzi.captureRoboImage
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.settings.core.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.InterfaceText
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.lens.runtime.ui.LocalLensClock
import io.github.mataku.nikol.lens.runtime.ui.LocalLensInput
import io.github.mataku.nikol.lens.runtime.ui.LocalLensShowsDocuments
import io.github.mataku.nikol.lens.runtime.ui.LocalLensSpinSteps
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTextField
import io.github.mataku.nikol.lens.runtime.ui.LensInput
import io.github.mataku.nikol.lens.runtime.ui.LensPanelView
import io.github.mataku.nikol.lens.runtime.ui.LensTextFieldHost
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import org.jetbrains.skia.Image
import java.io.File

/** The moment every golden scene is drawn at, so that a `ui.age` reads the same each run. */
const val GOLDEN_NOW = 1_780_000_000_000L

private const val WIDTH_DP = 280
private const val DENSITY = 2f

private val THEMES = listOf("default" to Theme.DEFAULT, "light" to Theme.LIGHT)

// The bundled font rather than the test's default system font, whose shapes change with the macOS version.
private val FIGTREE = InterfaceText(interfaceFontFamily(null), InterfaceType(DEFAULT_INTERFACE_FONT_SIZE))

// The share of pixels that may differ, for glyph edges that another macOS version rasterizes differently; kept under a 10dp dot, 0.28% of the smallest scene, so that losing one part still fails.
private val COMPARE = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.001f))

// Some parts lay out over frames, so the scene draws a second of them before it is captured.
// Each frame is closed at once: a snapshot kept alive makes Skia copy the whole surface on the next draw, native memory only a GC frees.
private fun ImageComposeScene.settled(): Image {
  for (frame in 0 until SETTLE_FRAMES) render(frame * FRAME_NANOS).close()
  return render(SETTLE_FRAMES * FRAME_NANOS)
}

private const val SETTLE_FRAMES = 60
private const val FRAME_NANOS = 16_666_667L
private const val DRAWS_LATER_TIMEOUT_MILLIS = 5_000L

private fun ImageComposeScene.png(): ByteArray = settled().use { image -> image.encodeToData()!!.use { it.bytes } }

// Waiting for the picture to change from its first frame would wait forever when the work ends before that frame, so it waits to differ from [before], drawn on its own.
// Polled: the work, such as parsing Markdown on Dispatchers.Default, belongs to the views under test and tells the scene nothing when it ends.
private fun ImageComposeScene.awaitDifferentFrom(before: ByteArray) {
  val until = System.currentTimeMillis() + DRAWS_LATER_TIMEOUT_MILLIS
  while (png().contentEquals(before)) {
    check(System.currentTimeMillis() < until) { "the scene still looked as before in $DRAWS_LATER_TIMEOUT_MILLIS ms" }
    @Suppress("SleepCall") Thread.sleep(20)
  }
}

private val goldens = File(System.getProperty("nikol.goldens") ?: error("nikol.goldens is not set; run the tests through Gradle"))

private fun scene(name: String, heightDp: Int, theme: Theme, tree: LensNode) =
  ImageComposeScene((WIDTH_DP * DENSITY).toInt(), (heightDp * DENSITY).toInt(), Density(DENSITY)) {
    CompositionLocalProvider(
      LocalInterfaceText provides FIGTREE,
      LocalLensClock provides { GOLDEN_NOW },
      LocalLensSpinSteps provides remember { mutableIntStateOf(0) },
      LocalLensShowsDocuments provides true,
      LocalLensInput provides LensInput({ _, _ -> }, { _, _ -> }),
      // Without a host a ui.textField draws nothing.
      LocalLensTextField provides LensTextFieldHost(submit = { _, _, _ -> }, cancel = {}, focused = { _, _ -> }),
    ) {
      LensPanelView(LensPanel(name, tree, error = null), theme, {}, Modifier.fillMaxSize())
    }
  }

/**
 * Draws [tree] in a lens panel named [name], in each theme, and records it as `<name>-<theme>.png` or compares it with the one recorded.
 * [heightDp] is the panel's height, the header included.
 * [before] is how [tree] looks until work off the UI thread ends, such as a Markdown document parsed on `Dispatchers.Default`; the capture waits until the scene no longer looks like it.
 */
fun golden(name: String, heightDp: Int, tree: LensNode, before: LensNode? = null) {
  for ((themeName, theme) in THEMES) {
    val unfinished = before?.let { node -> scene(name, heightDp, theme, node).let { blank -> try { blank.png() } finally { blank.close() } } }
    val scene = scene(name, heightDp, theme, tree)
    try {
      unfinished?.let(scene::awaitDifferentFrom)
      scene.settled().use { it.toComposeImageBitmap().captureRoboImage(goldens.resolve("$name-$themeName.png"), COMPARE) }
    } finally {
      scene.close()
    }
  }
}
