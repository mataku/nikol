package io.github.mataku.nikol.app.settings

import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.settings.core.MAX_SETTINGS_BYTES
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsCodec
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.configDirectory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.writeText

fun defaultConfigDirectory(): Path = Path(configDirectory(System.getenv("XDG_CONFIG_HOME"), System.getProperty("user.home")))

fun defaultSettingsPath(): Path = defaultConfigDirectory().resolve("settings.json")

class SettingsFile(val path: Path) {
  /** Null when there is no file; a file that is not a regular one or is larger than [MAX_SETTINGS_BYTES] throws, so that it counts as unreadable and is never written over. */
  fun read(): String? = try {
    // A named pipe would hold startup until something writes to it, and a link to /dev/zero would never end.
    if (path.exists() && !path.isRegularFile()) throw IOException("$path is not a regular file")
    readAtMost(path, MAX_SETTINGS_BYTES) ?: throw IOException("$path is larger than ${MAX_SETTINGS_BYTES / 1024} KiB")
  } catch (_: NoSuchFileException) {
    null
  }

  // Written to a temporary file and moved over, so that a crash mid-write cannot leave half a file behind.
  // The move goes to the file a link points to: moved over the link itself, it would replace a dotfiles link with a plain file.
  fun write(text: String) {
    val target = target()
    val directory = target.parent.createDirectories()
    // Next to the target rather than the link, since ATOMIC_MOVE fails across volumes.
    val temporary = Files.createTempFile(directory, "settings", ".tmp")
    try {
      temporary.writeText(text)
      // The temporary file is the owner's alone, which the move would give a settings file kept readable to others, as dotfiles often are.
      // Set after the write, so that a file the user keeps read-only is written and stays read-only.
      permissionsOf(target)?.let { Files.setPosixFilePermissions(temporary, it) }
      Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
      Files.deleteIfExists(temporary)
    }
  }

  fun backUp() {
    val target = target()
    if (target.exists()) Files.move(target, target.resolveSibling("${target.fileName}.bak"), REPLACE_EXISTING)
  }

  private fun target(): Path {
    var current = path.toAbsolutePath()
    repeat(MAX_LINKS) {
      if (!Files.isSymbolicLink(current)) return current
      // From the folder's real path, as the system does: inside a linked folder, "../x" means next to the folder the link points at.
      current = realFolder(current.parent).resolve(Files.readSymbolicLink(current)).normalize()
    }
    return current
  }

  private fun permissionsOf(file: Path): Set<PosixFilePermission>? = try {
    Files.getPosixFilePermissions(file)
  } catch (_: NoSuchFileException) {
    null
  }

  private fun realFolder(folder: Path): Path = try {
    folder.toRealPath()
  } catch (_: IOException) {
    folder
  }

  private companion object {
    const val MAX_LINKS = 8
  }
}

class SettingsSaver(private val file: SettingsFile, load: SettingsLoad) {
  private val executor = Executors.newSingleThreadExecutor { Thread(it, "nikol-settings").apply { isDaemon = true } }
  private val pending = AtomicReference<Settings?>()
  private var needsBackUp = load == SettingsLoad.PARTIAL

  fun save(settings: Settings) {
    if (pending.getAndSet(settings) == null) executor.execute(::writePending)
  }

  // The thread is a daemon so that it cannot keep the app alive, which means the last write is lost unless the app waits for it here.
  fun close() {
    executor.shutdown()
    executor.awaitTermination(2, TimeUnit.SECONDS)
  }

  private fun writePending() {
    val settings = pending.getAndSet(null) ?: return
    try {
      if (needsBackUp) {
        file.backUp()
        needsBackUp = false
      }
      file.write(SettingsCodec.encode(settings))
    } catch (e: Exception) {
      System.err.println("nikol: could not save settings to ${file.path}: $e")
    }
  }
}
