package io.github.mataku.nikol.site

import io.github.mataku.nikol.terminal.Theme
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

private const val REPOSITORY = "https://github.com/mataku/nikol"
private const val CATALOG = "https://mataku.github.io/nikol/lens/"
private val ATTRIBUTE = Regex("""\b(href|src)="([^"]*)"""")
private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

fun topPage(readme: String, theme: Theme = Theme.NEON): TopPage {
  val flavour = GFMFlavourDescriptor()
  val tree = MarkdownParser(flavour, false, CancellationToken.NonCancellable).buildMarkdownTreeFromString(readme as CharSequence)
  val pictures = mutableListOf<String>()
  var shown = 0
  val body = ATTRIBUTE.replace(HtmlGenerator(readme, tree, flavour).generateHtml()) { match ->
    val (name, value) = match.destructured
    val local = !SCHEME.containsMatchIn(value) && !value.startsWith("#") && !value.startsWith("/")
    if (name == "src") {
      if (local) pictures += value
      return@replace if (shown++ == 0) match.value else "src=\"$value\" loading=\"lazy\""
    }
    val target = when {
      value.startsWith(CATALOG) -> "lens/" + value.removePrefix(CATALOG)
      !local -> value
      value.endsWith("/") -> "$REPOSITORY/tree/develop/$value"
      else -> "$REPOSITORY/blob/develop/$value"
    }
    "href=\"$target\""
  }
  return TopPage(page(body.removePrefix("<body>").removeSuffix("</body>"), theme), pictures)
}

private fun page(body: String, theme: Theme): String {
  val line = theme.foreground.let { "rgba(${it shr 16 and 0xFF}, ${it shr 8 and 0xFF}, ${it and 0xFF}, 0.2)" }
  return """
    |<!doctype html>
    |<html lang="en">
    |<head>
    |<meta charset="utf-8">
    |<meta name="viewport" content="width=device-width, initial-scale=1">
    |<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self' https:; style-src 'unsafe-inline'; font-src 'self'">
    |<title>nikol</title>
    |<style>
    |@font-face { font-family: Figtree; font-weight: 400; font-display: swap; src: url("lens/fonts/Figtree-Regular.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 600; font-display: swap; src: url("lens/fonts/Figtree-SemiBold.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 700; font-display: swap; src: url("lens/fonts/Figtree-Bold.ttf"); }
    |:root {
    |  --bg: ${hex(theme.background)};
    |  --chrome: ${hex(theme.chrome)};
    |  --fg: ${hex(theme.foreground)};
    |  --dim: ${hex(theme.ansi[8])};
    |  --link: ${hex(theme.outline ?: theme.ansi[6])};
    |  --heading: ${hex(theme.cursor)};
    |  --line: $line;
    |  color-scheme: ${if (theme.isDark) "dark" else "light"};
    |}
    |body { margin: 0; background: var(--bg); color: var(--fg); font: 16px/1.6 Figtree, -apple-system, BlinkMacSystemFont, sans-serif; }
    |main, footer { max-width: 880px; margin: 0 auto; padding: 48px 24px; }
    |footer { padding-top: 0; color: var(--dim); font-size: 14px; }
    |h1 { font-size: 40px; margin: 8px 0; }
    |h2 { color: var(--heading); border-bottom: 1px solid var(--line); padding-bottom: 4px; margin-top: 48px; }
    |h3 { margin-top: 32px; }
    |a { color: var(--link); }
    |img { max-width: 100%; }
    |code { font: 0.9em ui-monospace, Menlo, monospace; background: var(--chrome); padding: 0.1em 0.35em; border-radius: 4px; }
    |pre { background: var(--chrome); padding: 12px 16px; border-radius: 8px; overflow: auto; }
    |pre code { padding: 0; background: none; }
    |table { border-collapse: collapse; }
    |th, td { border: 1px solid var(--line); padding: 6px 12px; text-align: left; vertical-align: top; }
    |</style>
    |</head>
    |<body>
    |<main>
    |$body
    |</main>
    |<footer><a href="lens/">Lens component catalog</a> · <a href="lens/licenses.html">Third-party licenses</a></footer>
    |</body>
    |</html>
    |
  """.trimMargin()
}

private fun hex(rgb: Int) = "#%06x".format(rgb and 0xFFFFFF)

fun main(args: Array<String>) {
  val (root, into) = args.map { Path.of(it).toAbsolutePath().normalize() }
  val page = topPage(root.resolve("README.md").readText())
  into.createDirectories()
  into.resolve("index.html").writeText(page.html)
  copyPictures(root, into, page.pictures)
}

/** The folders the README's pictures may come from, which `renderTopPage` declares as its inputs. */
val PICTURE_FOLDERS = listOf("docs/images", "packaging")

// Checked by the path as written and without following links, rather than by where a link leads: a link committed into docs/images would otherwise publish whatever it points at on the machine that builds the site.
fun copyPictures(root: Path, into: Path, pictures: List<String>) {
  for (picture in pictures) {
    val path = Path.of(picture)
    val written = path.normalize() == path && !path.isAbsolute && path.none { it.toString() == ".." }
    require(written && PICTURE_FOLDERS.any { path.startsWith(it) }) { "README.md shows $picture; a picture must sit in ${PICTURE_FOLDERS.joinToString(" or ")}" }
    val from = root.resolve(path)
    require(from.isRegularFile(LinkOption.NOFOLLOW_LINKS)) { "README.md shows $picture, which is not a file" }
    from.copyTo(into.resolve(path).apply { parent.createDirectories() }, overwrite = true)
  }
}
