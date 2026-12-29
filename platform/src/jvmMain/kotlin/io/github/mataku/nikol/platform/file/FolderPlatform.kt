package io.github.mataku.nikol.platform.file

import java.nio.file.Files
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.Path

fun nikolSupportFolder(): Path = Path(System.getProperty("user.home"), "Library", "Application Support", "nikol")

/**
 * Whether [path], which must be canonical, lies in the app the user installed, rather than in another build of it.
 * Case ignored: the app was installed as nikol.app before it became Nikol.app, and a copy left under the old name must keep the same workspaces and kept programs.
 */
fun isInInstalledApp(path: String): Boolean = path.startsWith("/Applications/Nikol.app/", ignoreCase = true)

fun nikolLogFolder(): Path = Path(System.getProperty("user.home"), "Library", "Logs", "nikol")

/**
 * Whether [path] lies under a root macOS's automounter maps in /etc/auto_master, at its own path or on the data volume it is reached through.
 * Reading there would mount another machine's share, or block on one that stopped answering.
 * The file system is case-insensitive by default, so `/NET` reaches `/net` too.
 */
fun isAutomounted(path: String): Boolean {
  val lower = path.lowercase().replace(REPEATED_SLASHES, "/")
  return AUTOMOUNT_ROOTS.any { lower == it || lower.startsWith("$it/") }
}

/**
 * Whether opening [path] would go through a root the automounter maps, by the links on its way too.
 * Each link is read rather than followed, since following one that leads there is what mounts the share.
 */
fun reachesAutomounted(path: String): Boolean {
  val rest = ArrayDeque(path.split('/'))
  var at = Path.of("/")
  var links = 0
  while (rest.isNotEmpty()) {
    val part = rest.removeFirst()
    if (part.isEmpty() || part == ".") continue
    if (part == "..") {
      at = at.parent ?: at
      continue
    }
    val next = at.resolve(part)
    if (isAutomounted(next.toString()) || startsAtLookupPrefix(next.toString())) return true
    val target = linkTarget(next)
    if (target == null) {
      at = next
      continue
    }
    // As many as macOS follows before it gives up, so what goes past it opens nothing.
    if (++links > MAX_LINKS) return false
    if (target.isAbsolute) at = Path.of("/")
    rest.addAll(0, target.toString().split('/'))
  }
  return false
}

private fun linkTarget(path: Path): Path? = try {
  Files.readSymbolicLink(path)
} catch (_: IOException) {
  null
}

/** Whether [path] starts at a name macOS reads as a way to look the rest up, such as `/.nofollow/net/x` for `/net/x`, which no check of names sees through. */
fun startsAtLookupPrefix(path: String): Boolean = path.split('/').firstOrNull { it.isNotEmpty() && it != "." && it != ".." }?.lowercase() in LOOKUP_PREFIXES

private val LOOKUP_PREFIXES = setOf(".nofollow", ".resolve", ".vol")
private const val MAX_LINKS = 32
private val AUTOMOUNT_ROOTS = listOf("/net", "/network", "/home").flatMap { listOf(it, "/system/volumes/data$it") }
private val REPEATED_SLASHES = Regex("/{2,}")
