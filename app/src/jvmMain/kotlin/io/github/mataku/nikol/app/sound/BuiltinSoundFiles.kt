package io.github.mataku.nikol.app.sound

import io.github.mataku.nikol.settings.core.sound.BUILTIN_SOUNDS
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

// Copied out of the jar because NSSound, and the players a Linux build would use, read a file path rather than a stream.
internal object BuiltinSoundFiles {
  private val folder: Path by lazy { Files.createTempDirectory("nikol-sounds").also { it.toFile().deleteOnExit() } }
  private val files = HashMap<String, Path?>()

  @Synchronized
  fun fileOf(name: String): Path? {
    if (name !in BUILTIN_SOUNDS) return null
    return files.getOrPut(name) {
      BuiltinSoundFiles::class.java.getResourceAsStream("/sounds/$name.wav")?.use { input ->
        folder.resolve("$name.wav").also {
          Files.copy(input, it, StandardCopyOption.REPLACE_EXISTING)
          it.toFile().deleteOnExit()
        }
      }
    }
  }
}
