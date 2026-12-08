package io.github.mataku.nikol.app.acknowledgements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AcknowledgementResourcesTest {
  private val list = AcknowledgementResources.load()

  @Test
  fun everyLicenseTextIsInTheApp() {
    val missing = list.flatMap { entry -> entry.texts.filter { AcknowledgementResources.text(it).isNullOrBlank() }.map { "${entry.name}: $it" } }
    assertEquals(emptyList(), missing, "add the license text under src/jvmMain/resources/acknowledgements")
  }

  @Test
  fun everyEntryNamesALicenseAndHasItsText() {
    assertTrue(list.all { it.licenses.isNotEmpty() && it.texts.isNotEmpty() }, list.filter { it.licenses.isEmpty() || it.texts.isEmpty() }.toString())
  }

  @Test
  fun theListHoldsTheJarsAndTheNativeLibraries() {
    val names = list.map { it.name }
    assertTrue("Kotlin Stdlib" in names, names.toString())
    assertTrue("libghostty-vt" in names, names.toString())
    assertTrue("Skia" in names, names.toString())
    assertTrue("JetBrains Runtime" in names, names.toString())
  }
}
