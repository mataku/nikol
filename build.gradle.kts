import java.security.MessageDigest

plugins {
  alias(libs.plugins.composeMultiplatform) apply false
  alias(libs.plugins.composeCompiler) apply false
  alias(libs.plugins.kotlinSerialization) apply false
  alias(libs.plugins.licensee) apply false
}

// native/ belongs to the repository rather than to the app: scripts/build-native.sh writes it, and both the app and the terminal server's tests load it.
val nativeNames = listOf("libghostty-vt.1.dylib", "ctty", "libnikol-webview.dylib")
val ownNative: File = layout.projectDirectory.dir("native").asFile

fun File.hasNativeFiles() = nativeNames.all { resolve(it).isFile }

// What scripts/build-native.sh writes to native/stamp: the libghostty-vt version it pins and the SHA-256 of ctty.c and webview.m, all as this checkout has them.
fun expectedNativeStamp(): String {
  val version = layout.projectDirectory.file("scripts/build-native.sh").asFile.readLines().firstOrNull { it.startsWith("VERSION=") }?.substringAfter("=")?.trim()
  val sources = listOf("ctty.c", "webview.m").map { name ->
    MessageDigest.getInstance("SHA-256").digest(ownNative.resolve(name).readBytes()).joinToString("") { "%02x".format(it) }
  }
  return (listOf(version) + sources).joinToString(" ")
}

fun File.nativeStamp(): String? = resolve("stamp").takeIf { it.isFile }?.readText()?.trim()

// A git worktree gets none of the ignored files, so one without its own native/ uses the main checkout's rather than downloading and building the same files again.
// Only when the main checkout's files were built from the libghostty-vt, ctty.c and webview.m this checkout has, so that a branch that changes either never runs the old files.
val nativeDir: File = run {
  if (ownNative.hasNativeFiles()) return@run ownNative
  val commonGitDir = try {
    providers.exec {
      commandLine("git", "rev-parse", "--path-format=absolute", "--git-common-dir")
      workingDir = layout.projectDirectory.asFile
      isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
  } catch (_: Exception) {
    ""
  }
  val main = commonGitDir.takeIf { it.isNotEmpty() }?.let { File(it).parentFile?.resolve("native") }
  main?.takeIf { it != ownNative && it.hasNativeFiles() && it.nativeStamp() == expectedNativeStamp() } ?: ownNative
}

extra["nikolNativeDir"] = nativeDir
extra["nikolNativeNames"] = nativeNames
