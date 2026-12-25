package io.github.mataku.nikol.site

import io.github.mataku.nikol.settings.core.terminal.Theme
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

class TopPage(val html: String, val pictures: List<String>)

/** A page of the site made from a Markdown file of the repository: where it is served, from the site's root, and the file. */
class MarkdownPage(val path: String, val source: String) {
  /** What leads from this page back to the site's root, such as "../" for a page in guide/. */
  val base: String get() = "../".repeat(path.count { it == '/' })

  val inGuide: Boolean get() = path.startsWith(GUIDE_FOLDER)
}

const val GUIDE_FOLDER = "guide/"

/**
 * The pages of the lens guide in the order its list shows them, by their file in docs/lenses; README.md, the guide's table of contents, is its first page.
 * Every Markdown file there must be named here, which TopPageTest checks, so that a new page of the guide is not left off the site.
 */
val GUIDE_FILES = listOf(
  "README.md", "first-lens.md", "basics.md", "components.md", "api.md",
  "popup.md", "side.md", "sidebar.md", "footer.md", "header.md", "chooser.md", "programs.md", "web-pages.md", "checking.md",
)

/** The pages made from Markdown: the top page, then the guide's. */
val MARKDOWN_PAGES = listOf(MarkdownPage("index.html", "README.md")) +
  GUIDE_FILES.map { MarkdownPage(GUIDE_FOLDER + if (it == "README.md") "index.html" else it.removeSuffix(".md") + ".html", "docs/lenses/$it") }

private const val CATALOG = "https://mataku.github.io/nikol/lens/"
private val ATTRIBUTE = Regex("""\b(href|src)="([^"]*)"""")
private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
private val HEADING = Regex("""<h([1-6])>(.*?)</h\1>""")
private val TITLE = Regex("""^# (.+)""")
private val TAG = Regex("<[^>]+>")
private val NOT_IN_ID = Regex("""[^\p{L}\p{N} _-]""")

fun topPage(readme: String, theme: Theme = Theme.NEON): TopPage = markdownPage(readme, MARKDOWN_PAGES.first(), emptyList(), theme)

/**
 * The heading on a Markdown file's first line, which names its page in the guide's list and its tab, as HTML text.
 * Only the first line, so that a `# comment` in a code block before it is not taken for it.
 */
fun markdownTitle(markdown: String): String {
  val title = TITLE.find(markdown.lineSequence().first())?.groupValues?.get(1)?.replace("`", "") ?: error("A page of the guide does not start with its title")
  return title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/**
 * [markdown], the text of [page]'s file, as the page, with [guide], each page of the guide and its title, in its list when [page] is one of them.
 * A link to another page's file goes to that page, and a link to any other file of the repository to it on GitHub.
 */
fun markdownPage(markdown: String, page: MarkdownPage, guide: List<Pair<MarkdownPage, String>>, theme: Theme = Theme.NEON): TopPage {
  val flavour = GFMFlavourDescriptor()
  val tree = MarkdownParser(flavour, false, CancellationToken.NonCancellable).buildMarkdownTreeFromString(markdown as CharSequence)
  val pictures = mutableListOf<String>()
  val folder = Path.of(page.source).parent
  var shown = 0
  val body = ATTRIBUTE.replace(withHeadingIds(HtmlGenerator(markdown, tree, flavour).generateHtml())) { match ->
    val (name, written) = match.destructured
    val local = !SCHEME.containsMatchIn(written) && !written.startsWith("#") && !written.startsWith("/")
    // Relative to the file's own folder, as GitHub reads it; the README sits at the root, where a link is the path itself.
    val value = if (local && folder != null) folder.resolve(written).normalize().toString() + (if (written.endsWith("/")) "/" else "") else written
    if (name == "src") {
      if (local) pictures += value
      val src = if (local) page.base + value else value
      return@replace if (shown++ == 0) "src=\"$src\"" else "src=\"$src\" loading=\"lazy\""
    }
    val path = value.substringBefore('#')
    val target = when {
      value.startsWith(CATALOG) -> page.base + "lens/" + value.removePrefix(CATALOG)
      !local -> value
      MARKDOWN_PAGES.any { it.source == path } -> page.base + MARKDOWN_PAGES.first { it.source == path }.path.removeSuffix("index.html") + value.removePrefix(path)
      value.endsWith("/") -> "$REPOSITORY/tree/develop/$value"
      else -> "$REPOSITORY/blob/develop/$value"
    }
    "href=\"$target\""
  }
  val title = if (page.inGuide) "${markdownTitle(markdown)} · Nikol lens guide" else "Nikol"
  return TopPage(page(body.removePrefix("<body>").removeSuffix("</body>"), page, title, if (page.inGuide) guide else emptyList(), theme), pictures)
}

// The ids GitHub gives its headings, so that a link such as #run-a-program works on the site as it does there; the generator gives none.
private fun withHeadingIds(html: String): String {
  val used = HashMap<String, Int>()
  return HEADING.replace(html) { match ->
    val (level, text) = match.destructured
    val plain = TAG.replace(text, "").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&amp;", "&")
    val slug = NOT_IN_ID.replace(plain.lowercase(), "").replace(' ', '-')
    val seen = used.getOrDefault(slug, 0)
    used[slug] = seen + 1
    val id = if (seen == 0) slug else "$slug-$seen"
    "<h$level id=\"$id\">$text</h$level>"
  }
}

private fun guideList(page: MarkdownPage, guide: List<Pair<MarkdownPage, String>>): String {
  if (guide.isEmpty()) return ""
  val items = guide.joinToString("") { (other, title) ->
    val mark = if (other.path == page.path) " aria-current=\"page\"" else ""
    "<li><a href=\"${page.base}${other.path.removeSuffix("index.html")}\"$mark>$title</a></li>"
  }
  return "<nav class=\"guide-list\" aria-label=\"Lens guide\"><ul>$items</ul></nav>"
}

private fun page(body: String, page: MarkdownPage, title: String, guide: List<Pair<MarkdownPage, String>>, theme: Theme): String {
  val pink = theme.cursor
  val cyan = theme.outline ?: theme.ansi[6]
  val base = page.base
  return """
    |<!doctype html>
    |<html lang="en">
    |<head>
    |<meta charset="utf-8">
    |<meta name="viewport" content="width=device-width, initial-scale=1">
    |<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self' https:; style-src 'unsafe-inline'; font-src 'self'">
    |<title>$title</title>
    |<link rel="icon" href="${base}lens/favicon.svg" type="image/svg+xml">
    |<link rel="icon" href="${base}lens/favicon.png" type="image/png">
    |<link rel="apple-touch-icon" href="${base}lens/apple-touch-icon.png">
    |<style>
    |@font-face { font-family: Figtree; font-weight: 400; font-display: swap; src: url("${base}lens/fonts/Figtree-Regular.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 600; font-display: swap; src: url("${base}lens/fonts/Figtree-SemiBold.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 700; font-display: swap; src: url("${base}lens/fonts/Figtree-Bold.ttf"); }
    |:root {
    |  --bg: ${hex(theme.background)};
    |  --chrome: ${hex(theme.chrome)};
    |  --fg: ${hex(theme.foreground)};
    |  --dim: ${hex(theme.ansi[8])};
    |  --pink: ${hex(pink)};
    |  --cyan: ${hex(cyan)};
    |  --pink-glow: ${rgba(pink, 0.55)};
    |  --cyan-glow: ${rgba(cyan, 0.45)};
    |  --line: ${rgba(theme.foreground, 0.2)};
    |  --neon-line: linear-gradient(90deg, var(--pink), var(--cyan));
    |  color-scheme: ${if (theme.isDark) "dark" else "light"};
    |}
    |body {
    |  margin: 0;
    |  color: var(--fg);
    |  font: 16px/1.6 Figtree, -apple-system, BlinkMacSystemFont, sans-serif;
    |  background:
    |    radial-gradient(ellipse 60% 40% at 10% 0%, ${rgba(pink, 0.16)}, transparent 70%),
    |    radial-gradient(ellipse 50% 35% at 95% 12%, ${rgba(cyan, 0.12)}, transparent 70%),
    |    var(--bg);
    |}
    |main, footer { max-width: 880px; margin: 0 auto; padding: 48px 24px; }
    |footer { padding-top: 16px; color: var(--dim); font-size: 14px; border-top: 1px solid transparent; border-image: var(--neon-line) 1; }
    |h1 { font-size: 48px; margin: 8px 0; letter-spacing: 0.02em; text-shadow: 0 0 6px var(--pink-glow), 0 0 24px var(--pink-glow), 0 0 48px var(--cyan-glow); }
    |h2 { color: var(--pink); text-shadow: 0 0 12px var(--pink-glow); padding-bottom: 6px; margin-top: 56px; border-bottom: 2px solid transparent; border-image: var(--neon-line) 1; }
    |h3 { color: var(--cyan); text-shadow: 0 0 10px var(--cyan-glow); margin-top: 32px; }
    |a { color: var(--cyan); text-decoration-color: var(--cyan-glow); text-underline-offset: 3px; }
    |a:hover { text-shadow: 0 0 8px var(--cyan-glow); text-decoration-color: var(--cyan); }
    |img { max-width: 100%; filter: drop-shadow(0 0 20px var(--pink-glow)); }
    |img[src$=".svg"] { filter: drop-shadow(0 0 18px var(--pink-glow)) drop-shadow(0 0 36px ${rgba(cyan, 0.2)}); }
    |code { font: 0.9em ui-monospace, Menlo, monospace; background: var(--chrome); padding: 0.1em 0.35em; border-radius: 4px; }
    |pre { background: var(--chrome); padding: 12px 16px; border-radius: 8px; overflow: auto; border: 1px solid ${rgba(cyan, 0.35)}; box-shadow: 0 0 16px ${rgba(cyan, 0.15)}; }
    |pre code { padding: 0; background: none; }
    |/* Scrolled on its own: a wide table would otherwise widen the whole page past a phone's screen. */
    |table { border-collapse: collapse; display: block; max-width: 100%; overflow-x: auto; }
    |th { color: var(--cyan); }
    |th, td { border: 1px solid var(--line); padding: 6px 12px; text-align: left; vertical-align: top; }
    |/* The guide's pages beside the one shown, as the catalog lists its components, and above it where the screen is too narrow for both. */
    |.guide { display: grid; grid-template-columns: 220px minmax(0, 1fr); max-width: 1160px; margin: 0 auto; }
    |.guide main { margin: 0; min-width: 0; }
    |.guide-list { position: sticky; top: var(--site-bar-height); align-self: start; max-height: calc(100vh - var(--site-bar-height)); overflow-y: auto; padding: 40px 0 24px 24px; box-sizing: border-box; }
    |.guide-list ul { list-style: none; margin: 0; padding: 0; }
    |.guide-list a { display: block; padding: 4px 10px; border-radius: 6px; color: var(--fg); text-decoration: none; font: 13px/1.5 ui-monospace, Menlo, monospace; opacity: 0.75; }
    |.guide-list a:hover { opacity: 1; text-shadow: none; background: var(--chrome); }
    |.guide-list a[aria-current] { opacity: 1; color: var(--pink); background: var(--chrome); }
    |@media (max-width: 900px) {
    |  .guide { display: block; }
    |  .guide-list { position: static; max-height: none; padding: 16px 24px 0; }
    |  .guide-list ul { display: flex; flex-wrap: wrap; gap: 4px; }
    |}
    |${siteBarStyle()}</style>
    |</head>
    |<body>
    |${siteBar(if (page.inGuide) GUIDE_LINK.path else null, base)}
    |${if (page.inGuide) "<div class=\"guide\">" else ""}${guideList(page, guide)}
    |<main>
    |$body
    |</main>
    |${if (page.inGuide) "</div>" else ""}
    |<footer><a href="${base}lens/licenses.html">Third-party licenses</a></footer>
    |</body>
    |</html>
    |
  """.trimMargin()
}

fun main(args: Array<String>) {
  val (root, into) = args.map { Path.of(it).toAbsolutePath().normalize() }
  into.createDirectories()
  val texts = MARKDOWN_PAGES.associateWith { root.resolve(it.source).readText() }
  val guide = MARKDOWN_PAGES.filter { it.inGuide }.map { it to markdownTitle(texts.getValue(it)) }
  for (page in MARKDOWN_PAGES) {
    val rendered = markdownPage(texts.getValue(page), page, guide)
    into.resolve(page.path).apply { parent.createDirectories() }.writeText(rendered.html)
    copyPictures(root, into, rendered.pictures)
  }
}

/** The folders the pages' pictures may come from, which `renderTopPage` declares as its inputs. */
val PICTURE_FOLDERS = listOf("docs/images", "packaging")

// Checked by the path as written and without following links, rather than by where a link leads: a link committed into docs/images would otherwise publish whatever it points at on the machine that builds the site.
fun copyPictures(root: Path, into: Path, pictures: List<String>) {
  for (picture in pictures) {
    val path = Path.of(picture)
    val written = path.normalize() == path && !path.isAbsolute && path.none { it.toString() == ".." }
    require(written && PICTURE_FOLDERS.any { path.startsWith(it) }) { "A page of the site shows $picture; a picture must sit in ${PICTURE_FOLDERS.joinToString(" or ")}" }
    val from = root.resolve(path)
    require(from.isRegularFile(LinkOption.NOFOLLOW_LINKS)) { "A page of the site shows $picture, which is not a file" }
    from.copyTo(into.resolve(path).apply { parent.createDirectories() }, overwrite = true)
  }
}
