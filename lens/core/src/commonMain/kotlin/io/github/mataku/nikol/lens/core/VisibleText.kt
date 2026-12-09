package io.github.mataku.nikol.lens.core

/** [text] without the characters that draw nothing yet change how the rest reads, such as direction overrides, zero-width and filler characters, line separators and tags. */
// Variation selectors (U+FE00-FE0F, U+E0100-E01EF) are kept although they show nothing on their own: emoji need U+FE0F to draw in color and Japanese names use the ideographic ones to pick a glyph, and they cannot reorder or disguise the text around them.
// Walked by code point rather than by Char: tag characters lie outside the Basic Multilingual Plane, and a Char filter sees only their surrogate halves.
fun visibleText(text: String): String {
  if (text.none { isInvisible(it) || it.isSurrogate() }) return text
  return buildString(text.length) {
    var index = 0
    while (index < text.length) {
      val char = text[index]
      if (char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
        val codePoint = 0x10000 + ((char.code - 0xD800) shl 10) + (text[index + 1].code - 0xDC00)
        if (!isInvisibleSupplementary(codePoint)) append(char).append(text[index + 1])
        index += 2
        continue
      }
      if (!isInvisible(char) && !char.isSurrogate()) append(char)
      index++
    }
  }
}

/**
 * [text] with each character [visibleText] removes, and each control character but the tab, written as its code point, such as `⟨U+202E⟩`.
 * For text that is read to check it, such as a diff, where a hidden direction override is what the reader most needs to see.
 */
fun revealedText(text: String): String {
  if (text.none { isInvisible(it) || it.isSurrogate() || isControl(it) }) return text
  return buildString(text.length + 16) {
    var index = 0
    while (index < text.length) {
      val char = text[index]
      if (char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
        val codePoint = 0x10000 + ((char.code - 0xD800) shl 10) + (text[index + 1].code - 0xDC00)
        if (isInvisibleSupplementary(codePoint)) appendMarker(codePoint) else append(char).append(text[index + 1])
        index += 2
        continue
      }
      if (isInvisible(char) || char.isSurrogate() || isControl(char)) appendMarker(char.code) else append(char)
      index++
    }
  }
}

private fun isControl(char: Char): Boolean = char.isISOControl() && char != '\t'

private fun StringBuilder.appendMarker(codePoint: Int) {
  append("⟨U+").append(codePoint.toString(16).uppercase().padStart(4, '0')).append('⟩')
}

private val FILLERS = setOf('͏', 'ᅟ', 'ᅠ', '᠎', 'ㅤ', 'ﾠ')

private fun isInvisible(char: Char): Boolean =
  char.category == CharCategory.FORMAT ||
    char.category == CharCategory.LINE_SEPARATOR ||
    char.category == CharCategory.PARAGRAPH_SEPARATOR ||
    char in FILLERS

private fun isInvisibleSupplementary(codePoint: Int): Boolean =
  codePoint in 0xE0000..0xE007F || codePoint in 0x1D173..0x1D17A || codePoint in 0x1BCA0..0x1BCA3
