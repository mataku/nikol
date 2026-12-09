package io.github.mataku.nikol.site

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The files `scripts/build-icon.sh` renders from `packaging/nikol.svg` were rendered from the SVG as it is now. */
class IconFilesTest {
  private val svg = Path.of("packaging/nikol.svg")
  private val stale = "packaging/nikol.svg changed after its icons were rendered; run scripts/build-icon.sh and commit its results"

  // The pictures themselves cannot be compared: Chrome draws them, and not to the same bytes on every machine.
  @Test
  fun theIconsWereRenderedFromThisSvg() {
    val hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(svg)).joinToString("") { "%02x".format(it) }
    assertEquals(Files.readString(Path.of("packaging/nikol.svg.sha256")).trim(), hash, stale)
  }

  @Test
  fun theFaviconIsTheSvgCroppedToItsBody() {
    val cropped = Files.readString(svg).replace(
      """width="1024" height="1024" viewBox="0 0 1024 1024"""",
      """width="824" height="824" viewBox="100 100 824 824"""",
    )
    assertEquals(cropped, Files.readString(Path.of("site/src/wasmJsMain/resources/favicon.svg")), stale)
  }
}
