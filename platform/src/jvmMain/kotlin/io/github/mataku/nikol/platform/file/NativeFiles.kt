package io.github.mataku.nikol.platform.file

import java.io.File

/** A file scripts/build-native.sh builds, in the folder the app is started with. */
fun nativeFile(name: String): File {
  val directory = checkNotNull(System.getProperty("nikol.native")) { "the nikol.native system property is not set" }
  val file = File(directory, name)
  check(file.isFile) { "$file is missing; run scripts/build-native.sh" }
  return file
}
