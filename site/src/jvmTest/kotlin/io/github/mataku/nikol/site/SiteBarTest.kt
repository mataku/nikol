package io.github.mataku.nikol.site

import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SiteBarTest {
  @Test
  fun theCatalogsPagesLeadBackUpToTheSite() {
    val bar = siteBar(CATALOG_LINK.path, "../")
    assertEquals(listOf("../", "../guide/", "../lens/", REPOSITORY), Regex("href=\"([^\"]*)\"").findAll(bar).map { it.groupValues[1] }.toList())
    assertContains(bar, "<a href=\"../lens/\" aria-current=\"page\">Components</a>")
  }

  @Test
  fun theBarGoesRightAfterTheBodyOpensAndItsStyleIntoTheHead() {
    val html = withSiteBar("<html><head><title>x</title></head><body class=\"licenses\"><main>m</main></body></html>", null)
    assertTrue(html.indexOf("<style>") < html.indexOf("</head>"))
    assertContains(html, "<body class=\"licenses\">\n<header class=\"site-bar\">")
    assertTrue("aria-current=" !in html)
  }

  @Test
  fun aPageWithoutAHeadOrABodyFailsTheBuild() {
    assertFailsWith<IllegalArgumentException> { withSiteBar("<main>m</main>", null) }
  }

  // The catalog's index.html is what the build takes the bar into, so that a change to it that drops its head or body fails here rather than on the site.
  @Test
  fun theCatalogsOwnPagesTakeTheBar() {
    for (name in listOf("index.html", "licenses.html")) {
      val html = withSiteBar(Path.of("site/src/wasmJsMain/resources/$name").readText(), null)
      assertTrue("class=\"site-bar\"" in html, name)
    }
  }
}
