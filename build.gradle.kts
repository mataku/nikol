import java.security.MessageDigest

plugins {
  alias(libs.plugins.composeMultiplatform) apply false
  alias(libs.plugins.composeCompiler) apply false
  alias(libs.plugins.kotlinSerialization) apply false
  alias(libs.plugins.licensee) apply false
}

// native/ belongs to the repository rather than to the app: scripts/build-native.sh writes it, and both the app and the terminal server's tests load it.
// Linux, where only the tests run, has no web view.
val nativeNames = if (System.getProperty("os.name").startsWith("Mac")) listOf("libghostty-vt.1.dylib", "ctty", "libnikol-webview.dylib") else listOf("libghostty-vt.so.1", "ctty")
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

// The modules each module's main code may depend on, as docs/development/modules.md explains: dependencies point from the app down, and feature modules such as lens:runtime build on the core modules, not on each other.
// A module missing here, or a dependency not listed for it, fails checkModules, which lintMain runs; a test's dependencies are not checked.
val allowedModuleDependencies = mapOf(
  ":app" to setOf(":agent-protocol", ":lens:core", ":settings-core", ":terminal:protocol", ":terminal:runtime", ":platform", ":ui-core", ":lens:runtime"),
  ":ui-core" to setOf(":settings-core", ":platform"),
  ":agent-protocol" to setOf(),
  ":settings-core" to setOf(),
  ":platform" to setOf(),
  ":cli" to setOf(":agent-protocol", ":lens:core", ":settings-core"),
  ":lint" to setOf(),
  ":lint:code" to setOf(),
  ":lint:architecture" to setOf(),
  ":lens" to setOf(),
  ":lens:core" to setOf(),
  ":lens:runtime" to setOf(":lens:core", ":lens:protocol", ":platform", ":ui-core"),
  ":lens:protocol" to setOf(),
  ":lens:server" to setOf(":lens:core", ":lens:protocol"),
  ":terminal" to setOf(),
  ":terminal:protocol" to setOf(),
  ":terminal:runtime" to setOf(":settings-core", ":terminal:protocol", ":platform"),
  ":terminal:server" to setOf(":terminal:protocol"),
  ":site" to setOf(":settings-core", ":ui-core", ":lens:runtime"),
)

val moduleDependencies = mutableMapOf<String, Set<String>>()
gradle.projectsEvaluated {
  subprojects.forEach { module ->
    moduleDependencies[module.path] = module.configurations
      .filter { !it.name.contains("Test") && (it.name.endsWith("Api") || it.name.endsWith("Implementation") || it.name.endsWith("CompileOnly") || it.name == "api" || it.name == "implementation" || it.name == "compileOnly") }
      // A capability asked for is the module's test fixtures, which must not ship: named apart from the module, so that allowing the module does not allow them.
      .flatMap { configuration -> configuration.dependencies.withType<ProjectDependency>().map { if (it.capabilitySelectors.isEmpty()) it.path else "the test fixtures of ${it.path}" } }
      .toSet()
  }
}

tasks.register("checkModules") {
  group = "verification"
  description = "Fails when a module depends on a module docs/development/modules.md does not allow it to."
  // Worked out here, after every module is evaluated, so that the action holds only strings and the configuration cache can store it.
  val problems = moduleDependencies.toSortedMap().flatMap { (module, dependencies) ->
    val allowed = allowedModuleDependencies[module] ?: return@flatMap listOf("$module is not listed in allowedModuleDependencies in build.gradle.kts")
    (dependencies - allowed).sorted().map { "$module depends on $it, which allowedModuleDependencies does not allow" }
  }
  check(moduleDependencies.isNotEmpty()) { "checkModules saw no modules" }
  inputs.property("problems", problems)
  doLast {
    check(problems.isEmpty()) { problems.joinToString("\n") }
  }
}
