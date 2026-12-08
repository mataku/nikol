package io.github.mataku.nikol.ui.core

import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle

const val DEFAULT_FONT_FAMILY = "Menlo"

private const val MEASURE_SIZE = 20f

// The returned family name is compared because matchFamilyStyle may hand back a different, merely similar family.
fun resolvedFamily(requested: String?): String = installedFamily(requested) ?: DEFAULT_FONT_FAMILY

const val SYSTEM_INTERFACE_FONT = "System"

const val BUNDLED_INTERFACE_FONT = "Figtree"

/** Null stands for the bundled font, which is also used when [requested] is not installed. */
fun resolvedInterfaceFamily(requested: String?): String? =
  if (requested == SYSTEM_INTERFACE_FONT) SYSTEM_INTERFACE_FONT else installedFamily(requested)

private fun installedFamily(requested: String?): String? {
  if (requested == null) return null
  val typeface = FontMgr.default.matchFamilyStyle(requested, FontStyle.NORMAL) ?: return null
  return typeface.familyName.takeIf { it.equals(requested, ignoreCase = true) }
}

/** Slow: opens every installed family, so call it off the UI thread. */
fun monospaceFamilies(): List<String> = installedFamilies().filter(::isMonospace)

fun installedFamilies(): List<String> {
  val manager = FontMgr.default
  return (0 until manager.familiesCount)
    .map(manager::getFamilyName)
    .filter { !it.startsWith(".") }
    .distinct()
    .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

// Measured rather than read from the font's fixed-pitch flag: fonts that add full-width CJK glyphs, such as Cica or HackGen, often leave the flag unset.
// Not every letter has to match: Cica's W is narrower than its other letters, and the terminal draws each letter in its own cell anyway.
private fun isMonospace(family: String): Boolean {
  val typeface = FontMgr.default.matchFamilyStyle(family, FontStyle.NORMAL) ?: return false
  val font = Font(typeface, MEASURE_SIZE)
  val glyphs = font.getUTF32Glyphs(PRINTABLE_ASCII)
  val widths = font.getWidths(glyphs)
  glyphs.forEachIndexed { i, glyph -> if (glyph.toInt() == 0) widths[i] = 0f }
  return looksMonospaced(widths)
}

private val PRINTABLE_ASCII = (0x21..0x7E).toList().toIntArray()

private const val MONOSPACE_SHARE = 0.9

internal fun looksMonospaced(widths: FloatArray): Boolean {
  val common = widths.filter { it > 0f }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return false
  return common.value >= widths.size * MONOSPACE_SHARE
}
