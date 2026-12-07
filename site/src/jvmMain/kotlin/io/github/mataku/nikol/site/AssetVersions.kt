package io.github.mataku.nikol.site

import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText

// Only what a <script> or <link> loads: an <a> leads to another page, whose own address the reader may bookmark or share.
private val ASSET = Regex("""(<(?:script|link)\b[^>]*?\s(?:src|href)=")([^":?#]+)(")""")

fun versionAssets(html: String, versionOf: (String) -> String?): String = ASSET.replace(html) { match ->
  val (before, path, after) = match.destructured
  val version = requireNotNull(versionOf(path)) { "The page loads $path, which the build lacks" }
  "$before$path?v=$version$after"
}

// Checked by the path as written and again by where it really is: a linked folder inside the built site would otherwise let a version be read from outside it.
fun contentVersion(folder: Path, path: String): String? {
  val file = folder.resolve(path).normalize()
  if (!file.startsWith(folder.normalize()) || !file.isRegularFile(LinkOption.NOFOLLOW_LINKS)) return null
  if (!file.toRealPath().startsWith(folder.toRealPath())) return null
  return MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }.take(VERSION_LENGTH)
}

private const val VERSION_LENGTH = 12

/** Writes each page of [from] into [into] with its assets versioned, and with what [around] adds to a page by its name. */
fun versionPages(from: Path, into: Path, around: (name: String, html: String) -> String = { _, html -> html }) {
  into.createDirectories()
  into.listDirectoryEntries("*.html").forEach { it.deleteExisting() }
  val versions = HashMap<String, String?>()
  for (page in from.listDirectoryEntries("*.html")) {
    into.resolve(page.name).writeText(around(page.name, versionAssets(page.readText()) { versions.getOrPut(it) { contentVersion(from, it) } }))
  }
}

object AssetVersions {
  @JvmStatic
  fun main(args: Array<String>) {
    val (from, into) = args.map { Path.of(it).toAbsolutePath().normalize() }
    versionPages(from, into) { name, html -> withSiteBar(html, if (name == "index.html") CATALOG_LINK.path else null) }
  }
}
