package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.CROSSFADE_MILLIS
import io.github.mataku.nikol.ui.core.crossfadeOnChange
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrossfadeTest {
  private var color by mutableStateOf(Color.Black)
  private val scene = ImageComposeScene(20, 20, Density(1f)) {
    Box(Modifier.fillMaxSize().crossfadeOnChange(color).background(color))
  }

  @AfterTest
  fun close() = scene.close()

  private fun redAt(millis: Long): Int {
    val bitmap = Bitmap.makeFromImage(scene.render(millis * 1_000_000))
    return (bitmap.getColor(10, 10) shr 16) and 0xFF
  }

  @Test
  fun theFirstFrameShowsTheContentAtOnce() {
    assertEquals(0, redAt(0))
  }

  @Test
  fun aNewKeyFadesFromTheLastFrameToTheNewContent() {
    redAt(0)
    redAt(16)
    color = Color.White
    val frames = (2..40).map { redAt(it * 16L) }
    assertTrue(frames.first() < 0x40, "first frame ${frames.first()}")
    assertTrue(frames.any { it in 0x40..0xC0 }, "no frame between: $frames")
    assertEquals(frames, frames.sorted(), "not steady: $frames")
    assertEquals(0xFF, frames.last())
    val fadingFrames = frames.count { it in 1..0xFE }
    assertTrue(fadingFrames * 16 in CROSSFADE_MILLIS - 64..CROSSFADE_MILLIS + 64, "fades over ${fadingFrames * 16} ms")
  }

  @Test
  fun aKeyChangedBackDuringTheFadeGoesOnFromWhatIsShown() {
    redAt(0)
    redAt(16)
    color = Color.White
    val fading = (2..10).map { redAt(it * 16L) }
    val before = fading.last()
    assertTrue(before in 1..0xFE, "not fading at the change: $before")
    color = Color.Black
    val frames = (11..50).map { redAt(it * 16L) }
    // The frame of the change shows the fade one frame further, so it may differ by about a frame's step, far less than the whole of the frame fading in.
    val step = before - fading[fading.size - 2]
    assertTrue(frames.first() - before in 0..2 * step, "jumps from $before to ${frames.first()}, a frame's step being $step")
    assertEquals(frames, frames.sortedDescending(), "not steady: $frames")
    assertEquals(0, frames.last())
  }

  @Test
  fun drawsAThemeChangeForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    var theme by mutableStateOf(Theme.DEFAULT)
    val state = AppState(
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
      activeWorkspace = WorkspaceId(1),
    )
    val sidebar = BundledSidebar(state)
    val shot = ImageComposeScene(240, 160, Density(2f)) {
      Box(Modifier.fillMaxSize().crossfadeOnChange(theme)) { sidebar.View(theme) }
    }
    try {
      shot.render(0)
      shot.render(16_000_000)
      theme = Theme.LIGHT
      for (frame in 2..24) {
        val image = shot.render(frame * 16_000_000L)
        if (frame % 4 == 2) File(directory, "crossfade-${(frame - 2) * 16}ms.png").writeBytes(image.encodeToData()!!.bytes)
      }
    } finally {
      sidebar.close()
      shot.close()
    }
  }
}
