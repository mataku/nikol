package io.github.mataku.nikol.site

import io.github.mataku.nikol.settings.core.terminal.Theme

/** A page the bar at the top of every page leads to: where it is served, from the site's root, and its name in the bar. */
class SiteLink(val path: String, val label: String)

const val REPOSITORY = "https://github.com/mataku/nikol"

val GUIDE_LINK = SiteLink(GUIDE_FOLDER, "Lens guide")

val CATALOG_LINK = SiteLink("lens/", "Components")

/** The bar's links to the site's pages, in order: one list for the pages made from Markdown and for the catalog's, so that a page added here shows on all of them. */
val SITE_LINKS = listOf(GUIDE_LINK, CATALOG_LINK)

/**
 * The bar at the top of a page served at [current], whose own path from the root of the site is [base], such as "../" for a page of the catalog.
 * Fixed colours of the Neon theme rather than the page's own, so that it looks the same over the dark top page and the catalog in either appearance.
 */
fun siteBar(current: String?, base: String): String {
  val links = SITE_LINKS.joinToString("") { link ->
    val mark = if (link.path == current) " aria-current=\"page\"" else ""
    "<a href=\"$base${link.path}\"$mark>${link.label}</a>"
  }
  return "<header class=\"site-bar\"><a class=\"site-name\" href=\"${base.ifEmpty { "./" }}\">Nikol</a><nav aria-label=\"Site\">" +
    "$links<a href=\"$REPOSITORY\">GitHub</a></nav></header>"
}

fun siteBarStyle(theme: Theme = Theme.NEON): String {
  val pink = hex(theme.cursor)
  val cyan = hex(theme.outline ?: theme.ansi[6])
  return """
    |:root { --site-bar-height: 48px; }
    |.site-bar {
    |  position: sticky; top: 0; z-index: 10; box-sizing: border-box; min-height: var(--site-bar-height);
    |  display: flex; align-items: center; gap: 24px; flex-wrap: wrap; padding: 8px 24px;
    |  background: ${hex(theme.background)}; color: ${hex(theme.foreground)};
    |  font: 14px/1.4 ui-monospace, Menlo, monospace;
    |  border-bottom: 1px solid transparent; border-image: linear-gradient(90deg, $pink, $cyan) 1;
    |  grid-column: 1 / -1;
    |}
    |.site-bar a { color: inherit; text-decoration: none; }
    |.site-bar .site-name { font-weight: 700; letter-spacing: 0.02em; }
    |.site-bar nav { display: flex; align-items: center; gap: 28px; margin-left: auto; }
    |.site-bar nav a { opacity: 0.75; padding: 2px 0; border-bottom: 2px solid transparent; }
    |.site-bar nav a:hover { opacity: 1; }
    |.site-bar nav a[aria-current] { opacity: 1; border-bottom-color: $pink; }
    |h1, h2, h3, h4 { scroll-margin-top: calc(var(--site-bar-height) + 16px); }
    |/* A phone held upright: one line that scrolls sideways rather than a bar that wraps to two and covers more of the page. */
    |@media (max-width: 640px) {
    |  .site-bar { flex-wrap: nowrap; gap: 12px; padding: 8px 12px; font-size: 12px; }
    |  .site-bar nav { gap: 16px; overflow-x: auto; white-space: nowrap; scrollbar-width: none; }
    |}
    |
  """.trimMargin()
}

/** [html], a page of the catalog served at [current] inside lens/, with the bar after its body opens and its style before its head closes. */
fun withSiteBar(html: String, current: String?): String {
  require("</head>" in html && "<body" in html) { "A page of the catalog lacks a head or a body" }
  val withStyle = html.replaceFirst("</head>", "<style>\n${siteBarStyle()}</style>\n</head>")
  val body = Regex("<body[^>]*>").find(withStyle)!!.range.last + 1
  return withStyle.substring(0, body) + "\n" + siteBar(current, "../") + withStyle.substring(body)
}

internal fun hex(rgb: Int) = "#%06x".format(rgb and 0xFFFFFF)

internal fun rgba(rgb: Int, alpha: Double) = "rgba(${rgb shr 16 and 0xFF}, ${rgb shr 8 and 0xFF}, ${rgb and 0xFF}, $alpha)"
