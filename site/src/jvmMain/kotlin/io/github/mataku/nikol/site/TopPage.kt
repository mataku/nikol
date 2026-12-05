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
  val pink = theme.cursor
  val cyan = theme.outline ?: theme.ansi[6]
  return """
    |<!doctype html>
    |<html lang="en">
    |<head>
    |<meta charset="utf-8">
    |<meta name="viewport" content="width=device-width, initial-scale=1">
    |<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self' https:; style-src 'unsafe-inline'; font-src 'self'">
    |<title>Nikol</title>
    |<link rel="icon" href="lens/favicon.svg" type="image/svg+xml">
    |<link rel="icon" href="lens/favicon.png" type="image/png">
    |<link rel="apple-touch-icon" href="lens/favicon.png">
    |<style>
    |@font-face { font-family: Figtree; font-weight: 400; font-display: swap; src: url("lens/fonts/Figtree-Regular.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 600; font-display: swap; src: url("lens/fonts/Figtree-SemiBold.ttf"); }
    |@font-face { font-family: Figtree; font-weight: 700; font-display: swap; src: url("lens/fonts/Figtree-Bold.ttf"); }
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
    |table { border-collapse: collapse; }
    |th { color: var(--cyan); }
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

private fun rgba(rgb: Int, alpha: Double) = "rgba(${rgb shr 16 and 0xFF}, ${rgb shr 8 and 0xFF}, ${rgb and 0xFF}, $alpha)"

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
