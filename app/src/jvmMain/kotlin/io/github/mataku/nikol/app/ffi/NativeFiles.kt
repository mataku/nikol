package io.github.mataku.nikol.app.ffi

import java.io.File

/** The name scripts/build-native.sh gives libghostty-vt on the system Nikol runs on; Linux has it for the tests. */
internal val ghosttyLibrary = if (System.getProperty("os.name").orEmpty().startsWith("Mac")) "libghostty-vt.1.dylib" else "libghostty-vt.so.1"

internal fun nativeFile(name: String): File {
  val directory = checkNotNull(System.getProperty("nikol.native")) { "the nikol.native system property is not set" }
  val file = File(directory, name)
  check(file.isFile) { "$file is missing; run scripts/build-native.sh" }
  return file
}
