package io.github.mataku.nikol.ui.core

import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontsTest {
  @Test
  fun theDefaultFontIsMenlo() {
    assertEquals("Menlo", resolvedFamily(null))
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = MAC_FONTS)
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
  @EnabledOnOs(OS.MAC, disabledReason = MAC_FONTS)
  fun theInterfaceUsesTheBundledFontByDefaultAndForAMissingFamily() {
    assertEquals(null, resolvedInterfaceFamily(null))
    assertEquals(null, resolvedInterfaceFamily("No Such Font 4f2a"))
    assertEquals("Helvetica", resolvedInterfaceFamily("helvetica"))
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = MAC_FONTS)
  fun theInterfaceFontListHoldsProportionalFamiliesToo() {
    val families = installedFamilies()
    assertTrue("Helvetica" in families)
    assertTrue("Menlo" in families)
    assertFalse(families.any { it.startsWith(".") })
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = MAC_FONTS)
  fun theFontListHoldsOnlyMonospacedFamilies() {
    val families = monospaceFamilies()
    assertTrue("Menlo" in families)
    assertTrue("Courier New" in families)
    assertFalse("Helvetica" in families)
    assertFalse(families.any { it.startsWith(".") })
    assertEquals(families.sortedWith(String.CASE_INSENSITIVE_ORDER), families)
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = "fontconfig also lists a weight such as JetBrains Mono Light as a family, and gives JetBrains Mono for it")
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
}

private const val MAC_FONTS = "it names fonts that come with macOS"
