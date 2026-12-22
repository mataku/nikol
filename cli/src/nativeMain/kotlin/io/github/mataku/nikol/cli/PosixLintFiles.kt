@file:OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)

package io.github.mataku.nikol.cli

import io.github.mataku.nikol.lens.core.FileInfo
import io.github.mataku.nikol.lens.core.FileState
import io.github.mataku.nikol.lens.core.LensLintFiles
import io.github.mataku.nikol.settings.core.SettingsLintFiles
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import platform.posix.O_NONBLOCK
import platform.posix.O_RDONLY
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.close
import platform.posix.closedir
import platform.posix.lstat
import platform.posix.open
import platform.posix.opendir
import platform.posix.readdir
import platform.posix.stat

object PosixLintFiles : LensLintFiles, SettingsLintFiles {
  private class Stat(val mode: Int, val size: Long)

  private fun stat(path: String, follow: Boolean = true): Stat? = memScoped {
    val buffer = alloc<stat>()
    val result = if (follow) stat(path, buffer.ptr) else lstat(path, buffer.ptr)
    // convert(), not toInt(): st_mode is 16 bits wide on macOS and 32 on Linux, and the metadata compilation of nativeMain, which ./gradlew assemble runs and the tests do not, rejects a call that names either width.
    if (result != 0) null else Stat(buffer.st_mode.convert(), buffer.st_size)
  }

  override fun folders(folder: String): List<String>? {
    if (stat(folder)?.let { it.mode and S_IFMT == S_IFDIR } != true) return null
    val dir = opendir(folder) ?: return null
    try {
      val names = ArrayList<String>()
      while (true) {
        val name = readdir(dir)?.pointed?.d_name?.toKString() ?: break
        if (name == "." || name == "..") continue
        if (stat("$folder/$name")?.let { it.mode and S_IFMT == S_IFDIR } == true) names += name
      }
      return names
    } finally {
      closedir(dir)
    }
  }

  override fun size(path: String): Long? = stat(path)?.takeIf { it.mode and S_IFMT == S_IFREG }?.size

  override fun exists(path: String): Boolean = stat(path) != null

  override fun info(path: String, root: String): FileInfo {
    val real = PosixPlatform.realpath(path)
    val realRoot = PosixPlatform.realpath(root)
    if (real == null || realRoot == null) return FileInfo(if (stat(path, follow = false) == null) FileState.MISSING else FileState.NOT_A_FILE)
    if (real != realRoot && !real.startsWith(realRoot.trimEnd('/') + "/")) return FileInfo(FileState.OUTSIDE)
    val found = stat(real) ?: return FileInfo(FileState.MISSING)
    return if (found.mode and S_IFMT == S_IFREG) FileInfo(FileState.REGULAR, found.size) else FileInfo(FileState.NOT_A_FILE)
  }

  // O_NONBLOCK so that a file swapped for a named pipe after info() cannot leave the lint waiting for a writer.
  override fun read(path: String, maxBytes: Long): String? {
    if (stat(path)?.let { it.mode and S_IFMT == S_IFREG } != true) return null
    val fd = open(path, O_RDONLY or O_NONBLOCK)
    if (fd < 0) return null
    return try {
      PosixPlatform.readAll(fd, maxBytes)?.decodeToString()
    } finally {
      close(fd)
    }
  }
}
