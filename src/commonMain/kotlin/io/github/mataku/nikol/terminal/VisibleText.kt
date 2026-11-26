package io.github.mataku.nikol.terminal

fun visibleText(text: String): String = text.filterNot(::isInvisibleFormatting)

private fun isInvisibleFormatting(c: Char): Boolean =
  c in '​'..'‏' || c in '‪'..'‮' || c in '⁠'..'⁩' || c == '﻿' || c == '؜'
