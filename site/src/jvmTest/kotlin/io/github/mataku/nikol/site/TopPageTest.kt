package io.github.mataku.nikol.site

import io.github.mataku.nikol.terminal.Theme
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TopPageTest {
  @Test
  fun tablesAndFencedCodeAreRendered() {
    val html = topPage("| A | B |\n|---|---|\n| 1 | 2 |\n\n```sh\nmake install\n```\n").html
    assertContains(html, "<table")
    assertContains(html, "<td>2</td>")
    assertContains(html, "<pre")
    assertContains(html, "make install")
  }

  @Test
  fun aLinkToAFileGoesToTheFileInTheRepository() {
    assertEquals(listOf("https://github.com/mataku/nikol/blob/develop/docs/settings.md"), hrefs(topPage("[Settings](docs/settings.md)").html))
  }

  @Test
  fun aLinkToAFolderGoesToTheFolderInTheRepository() {
    assertEquals(listOf("https://github.com/mataku/nikol/tree/develop/examples/lenses/"), hrefs(topPage("[examples](examples/lenses/)").html))
  }

  @Test
  fun aLinkToTheCatalogStaysOnTheSite() {
    assertEquals(listOf("lens/", "lens/#tree"), hrefs(topPage("[catalog](https://mataku.github.io/nikol/lens/) [tree](https://mataku.github.io/nikol/lens/#tree)").html))
  }

  @Test
  fun otherLinksAreKept() {
    assertEquals(listOf("https://ghostty.org", "#install"), hrefs(topPage("[Ghostty](https://ghostty.org) [Install](#install)").html))
  }

  @Test
  fun picturesStayBesideThePageAndAreListed() {
    val page = topPage("<p align=\"center\"><img src=\"packaging/nikol.svg\" alt=\"\"></p>\n\n![hero](docs/images/hero.png)\n\n![remote](https://example.com/a.png)\n")
    assertEquals(listOf("packaging/nikol.svg", "docs/images/hero.png"), page.pictures)
    assertContains(page.html, "src=\"docs/images/hero.png\"")
  }

  @Test
  fun picturesAfterTheFirstLoadWhenScrolledTo() {
    val html = topPage("![a](docs/images/a.png)\n\n![b](docs/images/b.png)\n").html
    assertContains(html, "src=\"docs/images/a.png\" ")
    assertContains(html, "src=\"docs/images/b.png\" loading=\"lazy\"")
    assertEquals(1, Regex("loading=").findAll(html).count())
  }

  @Test
  fun thePageAllowsNoScript() {
    val policy = Regex("Content-Security-Policy\" content=\"([^\"]*)\"").find(topPage("text").html)!!.groupValues[1]
    assertContains(policy, "default-src 'none'")
    assertFalse("script" in policy)
  }

  @Test
  fun aPictureIsCopiedBesideThePage() {
    val root = repository()
    root.resolve("docs/images").createDirectories().resolve("a.png").writeText("png")
    val into = root.resolve("out")
    copyPictures(root, into, listOf("docs/images/a.png"))
    assertEquals("png", into.resolve("docs/images/a.png").readText())
  }

  @Test
  fun aPictureOutsideThePictureFoldersFailsTheBuild() {
    val root = repository()
    root.resolve("examples").createDirectories().resolve("a.png").writeText("png")
    assertFailsWith<IllegalArgumentException> { copyPictures(root, root.resolve("out"), listOf("examples/a.png")) }
  }

  @Test
  fun aPathThatLeavesItsFolderFailsTheBuild() {
    val root = repository()
    root.resolve("docs/images").createDirectories()
    root.resolve("a.png").writeText("png")
    assertFailsWith<IllegalArgumentException> { copyPictures(root, root.resolve("out"), listOf("docs/images/../../a.png")) }
    assertFailsWith<IllegalArgumentException> { copyPictures(root, root.resolve("out"), listOf("docs/images/../../../${root.fileName}/a.png")) }
  }

  @Test
  fun aLinkIsNotFollowed() {
    val root = repository()
    val secret = Files.createTempFile("secret", ".png").also { it.writeText("secret") }
    root.resolve("docs/images").createDirectories().resolve("a.png").createSymbolicLinkPointingTo(secret)
    assertFailsWith<IllegalArgumentException> { copyPictures(root, root.resolve("out"), listOf("docs/images/a.png")) }
    assertFalse(root.resolve("out/docs/images/a.png").exists())
  }

  @Test
  fun theColorsAreTheThemes() {
    assertContains(topPage("text", Theme.NEON).html, "#283137")
    assertContains(topPage("text", Theme.LIGHT).html, "#f6f8fa")
  }

  @Test
  fun everyLinkAndPictureOfTheReadmeLeadsSomewhere() {
    val page = topPage(Path.of("README.md").readText())
    copyPictures(Path.of("").toAbsolutePath(), repository(), page.pictures)
    for (href in hrefs(page.html)) {
      when {
        href.startsWith(REPOSITORY_FILE) -> assertTrue(Path.of(href.removePrefix(REPOSITORY_FILE)).isRegularFile(), "$href is not a file")
        href.startsWith(REPOSITORY_FOLDER) -> assertTrue(Path.of(href.removePrefix(REPOSITORY_FOLDER)).isDirectory(), "$href is not a folder")
        href.startsWith("lens/") || href.startsWith("http") -> {}
        href.startsWith("#") -> assertContains(page.html, "id=\"${href.drop(1)}\"")
        else -> assertTrue(Path.of(href).exists(), "$href does not lead anywhere on the site")
      }
    }
  }

  private fun repository(): Path = Files.createTempDirectory("nikol-site")

  private fun hrefs(html: String) = Regex("<a href=\"([^\"]*)\"").findAll(html.substringAfter("<main>").substringBefore("</main>")).map { it.groupValues[1] }.toList()

  private companion object {
    const val REPOSITORY_FILE = "https://github.com/mataku/nikol/blob/develop/"
    const val REPOSITORY_FOLDER = "https://github.com/mataku/nikol/tree/develop/"
  }
}
