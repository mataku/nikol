package io.github.mataku.nikol.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import java.io.File
import kotlin.math.abs
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BundledInterfaceFontTest {
  private fun pixels(text: String, family: FontFamily, weight: FontWeight = FontWeight.Normal): ByteArray {
    val scene = ImageComposeScene(200, 40, Density(2f)) {
      BasicText(text, style = TextStyle(color = Color.Black, fontSize = 13.sp, fontFamily = family, fontWeight = weight))
    }
    try {
      return Bitmap.makeFromImage(scene.render()).readPixels()!!
    } finally {
      scene.close()
    }
  }

  @Test
  fun eachWeightIsItsOwnFigtreeFile() {
    for (file in listOf("Figtree-Regular.ttf", "Figtree-SemiBold.ttf", "Figtree-Bold.ttf")) {
      val bytes = javaClass.classLoader.getResourceAsStream("fonts/$file")!!.use { it.readBytes() }
      assertEquals("Figtree", FontMgr.default.makeFromData(Data.makeFromBytes(bytes))!!.familyName, file)
    }
  }

  @Test
  fun theDefaultInterfaceFontIsNotTheSystemFont() {
    assertFalse(pixels("Agents", interfaceFontFamily(null)).contentEquals(pixels("Agents", FontFamily.Default)))
  }

  @Test
  fun semiBoldAndBoldAreDrawnDifferently() {
    assertFalse(pixels("Agents", interfaceFontFamily(null), FontWeight.SemiBold).contentEquals(pixels("Agents", interfaceFontFamily(null), FontWeight.Bold)))
  }

  // Against Hiragino Sans named outright rather than the system font, which spaces the same Japanese glyphs a little tighter.
  @OptIn(ExperimentalTextApi::class)
  @Test
  fun japaneseFallsBackToHiragino() {
    val hiragino = inkedColumns("日本語の題名", FontFamily(SystemFont("Hiragino Sans")), "hiragino")
    val bundled = inkedColumns("日本語の題名", interfaceFontFamily(null), "bundled")
    assertTrue(abs((hiragino.last() - hiragino.first()) - (bundled.last() - bundled.first())) <= 2, "hiragino ${hiragino.first()}..${hiragino.last()}, bundled ${bundled.first()}..${bundled.last()}")
  }

  private fun inkedColumns(text: String, family: FontFamily, name: String): List<Int> {
    val scene = ImageComposeScene(200, 40, Density(2f)) {
      BasicText(text, style = TextStyle(color = Color.Black, fontSize = 13.sp, fontFamily = family))
    }
    try {
      val image = scene.render()
      System.getProperty("nikol.shots")?.let { directory -> File(directory, "japanese-$name.png").writeBytes(image.encodeToData()!!.bytes) }
      val bitmap = Bitmap.makeFromImage(image)
      return (0 until bitmap.width).filter { x -> (0 until bitmap.height).any { y -> bitmap.getColor(x, y) ushr 24 > 0x40 } }
    } finally {
      scene.close()
    }
  }

  @Test
  fun theSystemChoiceDrawsTheSystemFont() {
    assertContentEquals(pixels("Agents", FontFamily.Default), pixels("Agents", interfaceFontFamily(SYSTEM_INTERFACE_FONT)))
  }
}
