package io.github.mataku.nikol.platform.file

import java.nio.file.Path
import kotlin.io.path.Path

fun nikolSupportFolder(): Path = Path(System.getProperty("user.home"), "Library", "Application Support", "nikol")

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

private val AUTOMOUNT_ROOTS = listOf("/net", "/network", "/home").flatMap { listOf(it, "/system/volumes/data$it") }
private val REPEATED_SLASHES = Regex("/{2,}")
