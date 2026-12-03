package io.github.mataku.nikol.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FontsTest {
  @Test
  fun theDefaultFontIsMenlo() {
    assertEquals("Menlo", resolvedFamily(null))
  }

  @Test
  fun anInstalledFamilyIsUsed() {
    assertEquals("Courier New", resolvedFamily("Courier New"))
  }

  @Test
  fun aMissingFamilyFallsBackToMenlo() {
    assertEquals("Menlo", resolvedFamily("No Such Font 4f2a"))
  }

  @Test
  fun aFamilyIsMatchedWithoutRegardToCase() {
    assertEquals("Menlo", resolvedFamily("menlo"))
  }

  @Test
  fun theSystemFontCanBeChosenByName() {
    assertEquals(SYSTEM_INTERFACE_FONT, resolvedInterfaceFamily(SYSTEM_INTERFACE_FONT))
  }

  @Test
  fun theInterfaceUsesTheBundledFontByDefaultAndForAMissingFamily() {
    assertEquals(null, resolvedInterfaceFamily(null))
    assertEquals(null, resolvedInterfaceFamily("No Such Font 4f2a"))
    assertEquals("Helvetica", resolvedInterfaceFamily("helvetica"))
  }

  @Test
  fun theInterfaceFontListHoldsProportionalFamiliesToo() {
    val families = installedFamilies()
    assertTrue("Helvetica" in families)
    assertTrue("Menlo" in families)
    assertFalse(families.any { it.startsWith(".") })
  }

  @Test
  fun glyphsFromAMissingFamilyAreDrawnInMenlo() {
    assertEquals(Glyphs(14f).cellWidth, Glyphs(14f, "No Such Font 4f2a").cellWidth)
  }

  @Test
  fun glyphsGrowWithTheFontSize() {
    assertTrue(Glyphs(20f).cellHeight > Glyphs(14f).cellHeight)
  }

  @Test
  fun theFontListHoldsOnlyMonospacedFamilies() {
    val families = monospaceFamilies()
    assertTrue("Menlo" in families)
    assertTrue("Courier New" in families)
    assertFalse("Helvetica" in families)
    assertFalse(families.any { it.startsWith(".") })
    assertEquals(families.sortedWith(String.CASE_INSENSITIVE_ORDER), families)
  }

  @Test
  fun everyListedFamilyIsDrawnAsItself() {
    val mismatched = monospaceFamilies().filter { resolvedFamily(it) != it }
    assertEquals(emptyList(), mismatched)
  }

  @Test
  fun aFontWithOneNarrowLetterStillCountsAsMonospaced() {
    val cicaLike = FloatArray(94) { if (it == 'W'.code - 0x21) 9.49f else 10f }
    assertTrue(looksMonospaced(cicaLike))
  }

  @Test
  fun aProportionalFontDoesNotCountAsMonospaced() {
    val proportional = FloatArray(94) { 5f + it % 9 }
    assertFalse(looksMonospaced(proportional))
  }

  @Test
  fun missingLettersDoNotCountAsMonospaced() {
    assertFalse(looksMonospaced(FloatArray(94) { if (it < 20) 10f else 0f }))
  }

  @Test
  fun charactersFromTheSameFallbackFontShareOneFont() {
    val glyphs = Glyphs(14f, "Menlo")
    val (first, _) = glyphs.resolve('漢'.code, isBold = false)
    val (second, _) = glyphs.resolve('字'.code, isBold = false)
    assertSame(first, second)
  }
}
