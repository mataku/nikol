package io.github.mataku.nikol.app.ffi

import java.io.File

internal fun nativeFile(name: String): File {
  val directory = checkNotNull(System.getProperty("nikol.native")) { "the nikol.native system property is not set" }
  val file = File(directory, name)
  check(file.isFile) { "$file is missing; run scripts/build-native.sh" }
  return file
}
