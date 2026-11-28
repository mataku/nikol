package io.github.mataku.nikol.sound

import java.nio.file.Path

fun platformSounds(userFolder: Path): Sounds =
  if (System.getProperty("os.name").startsWith("Mac")) MacSounds(userFolder) else Sounds.NONE
