package io.github.mataku.nikol.site

import io.github.mataku.nikol.settings.core.terminal.Theme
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
  fun everyLinkAndPictureOfEveryPageLeadsSomewhere() {
    val texts = MARKDOWN_PAGES.associateWith { Path.of(it.source).readText() }
    val guide = MARKDOWN_PAGES.filter { it.inGuide }.map { it to markdownTitle(texts.getValue(it)) }
    val rendered = MARKDOWN_PAGES.associate { it.path to markdownPage(texts.getValue(it), it, guide) }
    for (page in MARKDOWN_PAGES) {
      val html = rendered.getValue(page.path).html
      copyPictures(Path.of("").toAbsolutePath(), repository(), rendered.getValue(page.path).pictures)
      for (href in hrefs(html)) {
        // Read from the page's own folder, as a browser does, back to a path from the site's root; a folder is its index.html.
        val written = href.substringBefore('#')
        val onSite = (Path.of(page.path).parent?.resolve(written) ?: Path.of(written)).normalize().toString()
        val target = if (written.endsWith("/")) Path.of(onSite, "index.html").toString() else onSite
        when {
          href.startsWith(REPOSITORY_FILE) -> assertTrue(Path.of(href.removePrefix(REPOSITORY_FILE)).isRegularFile(), "${page.path}: $href is not a file")
          href.startsWith(REPOSITORY_FOLDER) -> assertTrue(Path.of(href.removePrefix(REPOSITORY_FOLDER)).isDirectory(), "${page.path}: $href is not a folder")
          href.startsWith("http") || onSite.startsWith("lens/") || onSite == "lens" -> {}
          href.startsWith("#") -> assertContains(html, "id=\"${href.drop(1)}\"", message = "${page.path}: $href")
          target in rendered -> if ('#' in href) assertContains(rendered.getValue(target).html, "id=\"${href.substringAfter('#')}\"", message = "${page.path}: $href")
          else -> assertTrue(Path.of(onSite).exists(), "${page.path}: $href does not lead anywhere on the site")
        }
      }
    }
  }

  @Test
  fun aTitleIsTextInThePage() {
    assertEquals("Using &lt;ui.x&gt; &amp; more", markdownTitle("# Using `<ui.x>` & more\n\ntext"))
  }

  // A new page in docs/lenses would otherwise be left off the site without a word.
  @Test
  fun everyPageOfTheGuideIsOnTheSite() {
    val files = Path.of("docs/lenses").toFile().list { _, name -> name.endsWith(".md") }.orEmpty().sorted()
    assertEquals(files, GUIDE_FILES.sorted())
  }

  @Test
  fun aHeadingHasTheIdGitHubGivesIt() {
    val html = topPage("## Run a program\n\n### `ui.item` trees\n\n## Run a program\n").html
    assertContains(html, "<h2 id=\"run-a-program\">")
    assertContains(html, "<h3 id=\"uiitem-trees\">")
    assertContains(html, "<h2 id=\"run-a-program-1\">")
  }

  @Test
  fun aLinkToTheFileOfAnotherPageGoesToThatPage() {
    val basics = MARKDOWN_PAGES.first { it.source == "docs/lenses/basics.md" }
    val links = hrefs(markdownPage("# Basics\n\n[api](api.md) [state](api.md#state) [contents](README.md) [example](../../examples/lenses/) [catalog](https://mataku.github.io/nikol/lens/)", basics, emptyList()).html)
    assertEquals(listOf("../guide/api.html", "../guide/api.html#state", "../guide/", "https://github.com/mataku/nikol/tree/develop/examples/lenses/", "../lens/"), links)
    assertEquals(listOf("guide/"), hrefs(topPage("[guide](docs/lenses/README.md)").html))
  }

  @Test
  fun aPageOfTheGuideListsEveryPageWithItsOwnMarked() {
    val pages = MARKDOWN_PAGES.filter { it.inGuide }
    val guide = pages.mapIndexed { at, page -> page to "Page $at" }
    val html = markdownPage("# Title", pages[2], guide).html
    val list = html.substringAfter("class=\"guide-list\"").substringBefore("</nav>")
    assertEquals(pages.size, Regex("<li>").findAll(list).count())
    assertContains(list, "<a href=\"../${pages[2].path}\" aria-current=\"page\">Page 2</a>")
    assertTrue("class=\"guide-list\"" !in topPage("text").html)
  }

  @Test
  fun everyPageHasTheBarWithItsSectionMarked() {
    for (page in MARKDOWN_PAGES) {
      val html = markdownPage("# Title", page, emptyList()).html
      assertContains(html, "class=\"site-bar\"")
      val marked = Regex("<a href=\"([^\"]*)\" aria-current").findAll(html.substringAfter("site-bar").substringBefore("</header>")).map { it.groupValues[1] }.toList()
      assertEquals(if (page.inGuide) listOf("../guide/") else emptyList(), marked, page.path)
    }
  }

  private fun repository(): Path = Files.createTempDirectory("nikol-site")

  private fun hrefs(html: String) = Regex("<a href=\"([^\"]*)\"").findAll(html.substringAfter("<main>").substringBefore("</main>")).map { it.groupValues[1] }.toList()

  private companion object {
    const val REPOSITORY_FILE = "https://github.com/mataku/nikol/blob/develop/"
    const val REPOSITORY_FOLDER = "https://github.com/mataku/nikol/tree/develop/"
  }
}
