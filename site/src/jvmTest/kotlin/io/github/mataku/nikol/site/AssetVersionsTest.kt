package io.github.mataku.nikol.site

import java.nio.file.Files
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class AssetVersionsTest {
  private val versions = mapOf("catalog.css" to "c55", "host.js" to "h0", "fonts/a.ttf" to "f1")

  private fun versioned(html: String) = versionAssets(html) { versions[it] }

  @Test
  fun aScriptAndAStylesheetGetTheVersionOfTheirContent() {
    assertEquals(
      """<link rel="stylesheet" href="catalog.css?v=c55"><script src="host.js?v=h0"></script>""",
      versioned("""<link rel="stylesheet" href="catalog.css"><script src="host.js"></script>"""),
    )
  }

  @Test
  fun aFileInAFolderIsVersionedByItsPath() {
    assertEquals("""<link rel="preload" href="fonts/a.ttf?v=f1">""", versioned("""<link rel="preload" href="fonts/a.ttf">"""))
  }

  @Test
  fun linksAndAddressesOutsideThePageAreLeftAsTheyAre() {
    val html = """<a href="licenses.html">L</a><a href="./">Back</a><a id="guide" href="#">G</a><script src="https://example.com/x.js"></script>"""
    assertEquals(html, versioned(html))
  }

  @Test
  fun aFileThePageLoadsButTheBuildLacksFails() {
    val failure = assertFailsWith<IllegalArgumentException> { versioned("""<script src="missing.js"></script>""") }
    assertEquals("The page loads missing.js, which the build lacks", failure.message)
  }

  @Test
  fun theVersionChangesWithTheContentAndNotWithTheName() {
    val folder = Files.createTempDirectory("versions")
    folder.resolve("a.js").writeText("one")
    folder.resolve("b.js").writeText("one")
    val first = contentVersion(folder, "a.js")
    assertEquals(first, contentVersion(folder, "b.js"))
    folder.resolve("a.js").writeText("two")
    assertNotEquals(first, contentVersion(folder, "a.js"))
  }

  @Test
  fun aPathOutOfTheFolderHasNoVersion() {
    val folder = Files.createTempDirectory("versions").resolve("site")
    Files.createDirectories(folder)
    folder.parent.resolve("secret.js").writeText("x")
    assertNull(contentVersion(folder, "../secret.js"))
  }

  @Test
  fun aFileReachedThroughALinkedFolderHasNoVersion() {
    val root = Files.createTempDirectory("versions")
    val outside = Files.createDirectories(root.resolve("outside"))
    outside.resolve("secret.js").writeText("x")
    val folder = Files.createDirectories(root.resolve("site"))
    folder.resolve("sub").createSymbolicLinkPointingTo(outside)
    assertNull(contentVersion(folder, "sub/secret.js"))
  }

  @Test
  fun anAttributeThatOnlyEndsInSrcOrHrefIsLeftAsItIs() {
    val html = """<link data-href="unknown.css" href="catalog.css">"""
    assertEquals("""<link data-href="unknown.css" href="catalog.css?v=c55">""", versioned(html))
  }

  @Test
  fun aPageNoLongerBuiltIsRemovedFromTheVersionedPages() {
    val from = Files.createTempDirectory("dist")
    from.resolve("index.html").writeText("<p>")
    val into = Files.createTempDirectory("pages")
    into.resolve("old.html").writeText("<p>")
    versionPages(from, into)
    assertFalse(into.resolve("old.html").exists())
    assertTrue(into.resolve("index.html").exists())
  }

  @Test
  fun everyPageOfTheFolderIsWrittenVersionedToAnother() {
    val from = Files.createTempDirectory("dist")
    from.resolve("host.js").writeText("x")
    from.resolve("index.html").writeText("""<script src="host.js"></script>""")
    val into = Files.createTempDirectory("pages")
    versionPages(from, into)
    assertEquals("""<script src="host.js?v=${contentVersion(from, "host.js")}"></script>""", into.resolve("index.html").readText())
  }
}
