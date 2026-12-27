package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.reachesAutomounted
import io.github.mataku.nikol.platform.file.startsAtLookupPrefix
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** The [texts] a lens passed for a command's parameters, the [ttys] of its own terminals, and what hears why a value was refused. */
class PassedValues(val texts: List<String>, val ttys: Set<String>, val onRefused: (String) -> Unit) {
  companion object {
    val NONE = PassedValues(emptyList(), emptySet()) {}
  }
}

/**
 * Whether one of [texts] leads to a device other than [ttys], such as another tab's terminal, once links are followed: macOS keeps a link to `/`
 * in `/Volumes`, under the startup disk's name, so a path that does not start at `/dev` can still end there.
 * A relative one is read against [folder] and against each folder another names, since one parameter may be the folder another is read from, as with git's `-C`.
 * What can write a link on the way, which a lens cannot, could still change it between this look and the program's own.
 */
internal fun reachesOtherDevice(texts: List<String>, folder: Path, ttys: Set<String>): Boolean {
  val (absolute, relative) = texts.distinct().mapNotNull(::pathOf).partition { it.isAbsolute }
  val named = absolute + relative.map(folder::resolve)
  if (named.any { isOtherDevice(it, ttys) }) return true
  // Folders only: nothing is read from under a file, and a list of files would otherwise be looked at once for each file of another.
  return named.filter { !reachesAutomounted(it.toString()) && Files.isDirectory(it) }.any { base -> relative.any { isOtherDevice(base.resolve(it), ttys) } }
}

private fun isOtherDevice(path: Path, ttys: Set<String>): Boolean {
  if (startsAtLookupPrefix(path.toString())) return true
  // Not looked at, since the look would mount another machine's share for a value the program may never open, such as a container's name.
  if (reachesAutomounted(path.toString())) return false
  return try {
    val real = path.toRealPath()
    // The name as well as the kind: the folder /dev is no device itself, but a program given it can open what is in it.
    val inDev = real.nameCount > 0 && real.getName(0).toString().equals("dev", ignoreCase = true)
    // A repository may hold links to /dev/null, such as a masked systemd unit, and nothing is read from it.
    (inDev || isDeviceFile(real)) && real.toString() != "/dev/null" && ttys.none { it.equals(real.toString(), ignoreCase = true) }
  } catch (_: IOException) {
    // Nothing is there, so there is nothing to open.
    false
  }
}

private fun isDeviceFile(path: Path): Boolean = (Files.getAttribute(path, "unix:mode") as Int and FILE_KIND) in DEVICE_KINDS

private fun pathOf(text: String): Path? = try {
  Path.of(text)
} catch (_: InvalidPathException) {
  null
}

// S_IFMT, and S_IFCHR and S_IFBLK, from sys/stat.h.
private const val FILE_KIND = 0xF000
private val DEVICE_KINDS = setOf(0x2000, 0x6000)
