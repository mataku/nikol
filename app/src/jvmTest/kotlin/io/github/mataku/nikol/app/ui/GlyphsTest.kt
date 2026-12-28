package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.NEEDS_MENLO
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@EnabledOnOs(OS.MAC, disabledReason = NEEDS_MENLO)
class GlyphsTest {
  @Test
  fun glyphsFromAMissingFamilyAreDrawnInMenlo() {
    assertEquals(Glyphs(14f).cellWidth, Glyphs(14f, "No Such Font 4f2a").cellWidth)
  }

  @Test
  fun glyphsGrowWithTheFontSize() {
    assertTrue(Glyphs(20f).cellHeight > Glyphs(14f).cellHeight)
  }

  @Test
  fun charactersFromTheSameFallbackFontShareOneFont() {
    val glyphs = Glyphs(14f, "Menlo")
    val (first, _) = glyphs.resolve('漢'.code, isBold = false)
    val (second, _) = glyphs.resolve('字'.code, isBold = false)
    assertSame(first, second)
  }
}
