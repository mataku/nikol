package io.github.mataku.nikol.app.sound

import io.github.mataku.nikol.settings.core.sound.Sounds
import java.nio.file.Path

fun platformSounds(userFolder: Path): Sounds =
  if (System.getProperty("os.name").startsWith("Mac")) MacSounds(userFolder) else Sounds.NONE
