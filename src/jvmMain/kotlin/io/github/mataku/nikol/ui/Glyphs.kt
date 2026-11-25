package io.github.mataku.nikol.ui

import org.jetbrains.skia.Font
import org.jetbrains.skia.FontEdging
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Typeface
import kotlin.math.ceil

private const val FAMILY = "Menlo"

class Glyphs(private val fontSize: Float) {
  private val manager = FontMgr.default
  private val regular = font(checkNotNull(manager.matchFamilyStyle(FAMILY, FontStyle.NORMAL)) { "$FAMILY is missing" })
  private val bold = font(checkNotNull(manager.matchFamilyStyle(FAMILY, FontStyle.BOLD)) { "$FAMILY is missing" })
  private val resolved = HashMap<Long, Pair<Font, Short>>()

  val cellWidth: Float = regular.measureTextWidth("M")
  val ascent: Float = -regular.metrics.ascent
  val cellHeight: Float = ceil(-regular.metrics.ascent + regular.metrics.descent + regular.metrics.leading)

  fun resolve(codepoint: Int, isBold: Boolean): Pair<Font, Short> =
    resolved.getOrPut((codepoint.toLong() shl 1) or (if (isBold) 1 else 0)) {
      val base = if (isBold) bold else regular
      val glyph = base.getUTF32Glyph(codepoint)
      if (glyph.toInt() != 0) return@getOrPut base to glyph
      val style = if (isBold) FontStyle.BOLD else FontStyle.NORMAL
      val fallback = manager.matchFamilyStyleCharacter(FAMILY, style, arrayOf("ja"), codepoint) ?: return@getOrPut base to glyph
      font(fallback).let { it to it.getUTF32Glyph(codepoint) }
    }

  private fun font(typeface: Typeface) = Font(typeface, fontSize).apply {
    edging = FontEdging.ANTI_ALIAS
    isSubpixel = true
  }
}
