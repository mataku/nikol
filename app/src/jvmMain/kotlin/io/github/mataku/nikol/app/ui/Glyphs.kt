package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.resolvedFamily
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontEdging
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Typeface
import kotlin.math.ceil

class Glyphs(private val fontSize: Float, requestedFamily: String? = null) {
  private val manager = FontMgr.default
  private val family = resolvedFamily(requestedFamily)
  private val regular = font(checkNotNull(manager.matchFamilyStyle(family, FontStyle.NORMAL)) { "${family} is missing" })
  private val bold = font(manager.matchFamilyStyle(family, FontStyle.BOLD) ?: regular.typeface!!)
  // Bounded, since each codepoint a program prints adds an entry; a full screen of distinct characters fits many times over.
  private val resolved = LruCache<Long, Pair<Font, Short>>(RESOLVED_GLYPHS)

  // One Font per fallback typeface rather than per character: the system returns a new Typeface for each lookup, and a Font for each kanji in a log would be thousands, which also split a row into a run per character.
  private val fallbacks = HashMap<Long, Font>()

  val cellWidth: Float = regular.measureTextWidth("M")
  val ascent: Float = -regular.metrics.ascent
  val cellHeight: Float = ceil(-regular.metrics.ascent + regular.metrics.descent + regular.metrics.leading)

  // ASCII, which fills most cells, is looked up in an array: the cache's key would box a Long for each cell, and its order of use would be relinked.
  private val ascii = arrayOfNulls<Pair<Font, Short>>(ASCII * 2)

  fun resolve(codepoint: Int, isBold: Boolean): Pair<Font, Short> {
    if (codepoint in 0 until ASCII) {
      val index = (codepoint shl 1) or (if (isBold) 1 else 0)
      return ascii[index] ?: lookUp(codepoint, isBold).also { ascii[index] = it }
    }
    return resolved.getOrPut((codepoint.toLong() shl 1) or (if (isBold) 1 else 0)) { lookUp(codepoint, isBold) }
  }

  private fun lookUp(codepoint: Int, isBold: Boolean): Pair<Font, Short> {
    val base = if (isBold) bold else regular
    val glyph = base.getUTF32Glyph(codepoint)
    if (glyph.toInt() != 0) return base to glyph
    val style = if (isBold) FontStyle.BOLD else FontStyle.NORMAL
    val fallback = manager.matchFamilyStyleCharacter(family, style, arrayOf("ja"), codepoint) ?: return base to glyph
    val font = fallbacks.getOrPut((fallback.uniqueId.toLong() shl 1) or (if (isBold) 1 else 0)) { font(fallback) }
    return font to font.getUTF32Glyph(codepoint)
  }

  private fun font(typeface: Typeface) = Font(typeface, fontSize).apply {
    edging = FontEdging.ANTI_ALIAS
    isSubpixel = true
  }

  private companion object {
    const val RESOLVED_GLYPHS = 16_384
    const val ASCII = 128
  }
}
