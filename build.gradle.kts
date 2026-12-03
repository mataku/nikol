import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaInstallationMetadata
import org.gradle.jvm.toolchain.JavaLauncher
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
  alias(libs.plugins.kotlinSerialization)
  alias(libs.plugins.licensee)
}

// Licensee copies its report into the app only for Android, so the JVM app gets it through this task.
val artifactLicenses = tasks.register<Copy>("artifactLicenses") {
  dependsOn("licenseeJvm")
  from(layout.buildDirectory.file("reports/licensee/jvm/artifacts.json")) { into("acknowledgements") }
  into(layout.buildDirectory.dir("generated/acknowledgements"))
}

kotlin {
  jvm()
  // Only compiles commonMain: with a JVM target alone, JVM APIs used in commonMain would still build.
  macosArm64()
  sourceSets {
    commonMain.dependencies {
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
      implementation(project(":protocol"))
      implementation(project(":mod-core"))
      implementation(project(":settings-core"))
      implementation(project(":terminal-protocol"))
    }
    jvmMain.configure { resources.srcDir(artifactLicenses) }
    jvmMain.dependencies {
      implementation(libs.compose.runtime)
      implementation(libs.compose.foundation)
      implementation(libs.compose.ui)
      implementation(libs.compose.components.resources)
      implementation(compose.desktop.currentOs)
      implementation(libs.kotlinx.coroutines.swing)
      implementation(libs.jbr.api)
      implementation(libs.quickjs.kt)
      implementation(project(":os-bridge"))
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
    }
  }
}

licensee {
  allow("Apache-2.0")
}

// Adding the Compose runtime to commonMain instead would let Compose state leak into code that must stay toolkit free.
composeCompiler {
  targetKotlinPlatforms.set(setOf(KotlinPlatformType.jvm))
  stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
  if (providers.gradleProperty("composeReports").isPresent) {
    reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
    metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
  }
}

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

// A web view is laid over the NSView of AWT's window, whose pointer only AWT's internal classes know.
fun nativeArgs(directory: File) = listOf(
  "--enable-native-access=ALL-UNNAMED",
  "-Dnikol.native=${directory.absolutePath}",
  "--add-exports=java.desktop/sun.awt=ALL-UNNAMED",
  "--add-exports=java.desktop/sun.lwawt=ALL-UNNAMED",
  "--add-exports=java.desktop/sun.lwawt.macosx=ALL-UNNAMED",
)

// The app reads these files at launch, so a bundle built without them fails only when opened, and `open` reports just "unknown error".
val nativeFiles = nativeNames.map { nativeDir.resolve(it) }
val checkNative = tasks.register("checkNative") {
  doLast {
    val missing = nativeFiles.filterNot { it.isFile }
    if (missing.isNotEmpty()) {
      throw GradleException("${missing.joinToString()} missing; run scripts/build-native.sh")
    }
  }
}
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
  dependsOn(checkNative)
}

val cliForTests = project(":cli").layout.buildDirectory.file("bin/macosArm64/debugExecutable/nikol.kexe")
val terminalServerForTests = project(":terminal-server").layout.buildDirectory.file("bin/macosArm64/debugExecutable/nikol-terminal-server.kexe")

tasks.named<Test>("jvmTest") {
  dependsOn(":cli:linkDebugExecutableMacosArm64", ":terminal-server:linkDebugExecutableMacosArm64")
  systemProperty("nikol.cli", cliForTests.get().asFile.absolutePath)
  systemProperty("nikol.terminalServer", terminalServerForTests.get().asFile.absolutePath)
  for (folder in listOf("docs/mods", "examples/mods", "plugins/nikol")) {
    inputs.dir(folder).withPropertyName(folder).withPathSensitivity(PathSensitivity.RELATIVE)
  }
  maxParallelForks = if (providers.environmentVariable("CI").orNull == "true") Runtime.getRuntime().availableProcessors() else 1
}

tasks.withType<Test>().configureEach {
  jvmArgs(nativeArgs(nativeDir))
  // The path alone is an input through jvmArgs; the files are too, so that rebuilding them, here or in the main checkout, runs the tests again.
  inputs.files(nativeNames.map { nativeDir.resolve(it) }).withPropertyName("nativeFiles").withPathSensitivity(PathSensitivity.NONE)
  // Not java.awt.headless, which would fail the tests that build AWT components; this only keeps the test JVM out of the Dock and from taking focus.
  systemProperty("apple.awt.UIElement", "true")
  testLogging {
    events("failed")
    exceptionFormat = TestExceptionFormat.FULL
    showStackTraces = false
  }
  providers.gradleProperty("shots").orNull?.let { systemProperty("nikol.shots", it) }
}

val prepareCliResources = tasks.register<Sync>("prepareCliResources") {
  dependsOn(":cli:linkReleaseExecutableMacosArm64", ":terminal-server:linkReleaseExecutableMacosArm64")
  from(project(":cli").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol.kexe")) {
    rename { "nikol" }
  }
  from(project(":terminal-server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe")) {
    rename { "nikol-terminal-server" }
  }
  into(layout.buildDirectory.dir("cli-resources/macos-arm64"))
  filePermissions { unix("rwxr-xr-x") }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
  dependsOn(prepareCliResources)
}

// Compose copies app resources without their mode bits.
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
  val resources = layout.buildDirectory.dir("compose/binaries/main${if (name.startsWith("createRelease")) "-release" else ""}/app/nikol.app/Contents/app/resources")
  doLast { listOf("nikol", "nikol-terminal-server").forEach { resources.get().file(it).asFile.setExecutable(true, false) } }
}

compose.desktop {
  application {
    mainClass = "io.github.mataku.nikol.MainKt"
    javaHome = javaToolchains.launcherFor { useJbr() }.get().metadata.installationPath.asFile.absolutePath
    jvmArgs(*nativeArgs(nativeDir).toTypedArray(), "-Xdock:name=Nikol")
    nativeDistributions {
      appResourcesRootDir.set(layout.buildDirectory.dir("cli-resources"))
      macOS {
        // Only the name people see is capitalized; packageName, the bundle ID and file paths stay "nikol".
        dockName = "Nikol"
        minimumSystemVersion = "26.0"
        iconFile.set(project.file("packaging/nikol.icns"))
        infoPlist {
          // Compose already writes CFBundleName from packageName, and the menu bar shows CFBundleName, not CFBundleDisplayName.
          // The second CFBundleName here wins, since macOS keeps the last of duplicate keys; changing packageName instead would rename the bundle and its paths.
          extraKeysRawXml = """
            |  <key>CFBundleName</key>
            |  <string>Nikol</string>
            |  <key>CFBundleDisplayName</key>
            |  <string>Nikol</string>
          """.trimMargin()
        }
      }
    }
  }
}

// The Dock labels a bare java process "java", shows the Java icon and ignores -Xdock:name, so run starts the JBR through a symlink inside a minimal .app.
// macOS then reads that bundle's Info.plist for the name and the icon, while the real JBR still runs.
// A renamed copy of java would not help, because the launcher re-execs JAVA_HOME/bin/java; runDistributable would, but it runs jpackage on every launch.
val runBundle = layout.buildDirectory.dir("run-bundle/nikol.app")
val prepareRunBundle = tasks.register("prepareRunBundle") {
  val javaExecutable = javaToolchains.launcherFor { useJbr() }.get().executablePath.asFile.absolutePath
  val iconFile = project.file("packaging/nikol.icns")
  inputs.property("javaExecutable", javaExecutable)
  inputs.file(iconFile)
  outputs.dir(runBundle)
  doLast {
    val contents = runBundle.get().dir("Contents").asFile
    contents.deleteRecursively()
    contents.resolve("MacOS").mkdirs()
    contents.resolve("Resources").mkdirs()
    iconFile.copyTo(contents.resolve("Resources/nikol.icns"))
    // A separate bundle ID keeps the Dock and macOS permissions of this run apart from the packaged app.
    contents.resolve("Info.plist").writeText(
      """
      |<?xml version="1.0" encoding="UTF-8"?>
      |<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
      |<plist version="1.0">
      |<dict>
      |  <key>CFBundleName</key>
      |  <string>Nikol</string>
      |  <key>CFBundleExecutable</key>
      |  <string>nikol</string>
      |  <key>CFBundleIdentifier</key>
      |  <string>io.github.mataku.nikol.dev</string>
      |  <key>CFBundlePackageType</key>
      |  <string>APPL</string>
      |  <key>CFBundleIconFile</key>
      |  <string>nikol.icns</string>
      |</dict>
      |</plist>
      |
      """.trimMargin(),
    )
    Files.createSymbolicLink(contents.resolve("MacOS/nikol").toPath(), Path.of(javaExecutable))
  }
}

val runBundleLauncher = javaToolchains.launcherFor { useJbr() }.zip(runBundle.map { it.file("Contents/MacOS/nikol") }, ::RunBundleJavaLauncher)

// Set after evaluation, because the Compose plugin points run at the JBR java while it configures the application.
afterEvaluate {
  tasks.named<JavaExec>("run") {
    dependsOn(prepareRunBundle, ":terminal-server:linkReleaseExecutableMacosArm64")
    if (!providers.gradleProperty("noTerminalServer").isPresent) {
      systemProperty("nikol.terminalServer", project(":terminal-server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe").get().asFile.absolutePath)
    }
    javaLauncher.set(runBundleLauncher)
    setExecutable(runBundle.get().file("Contents/MacOS/nikol").asFile.absolutePath)
  }
}

class RunBundleJavaLauncher(private val toolchain: JavaLauncher, private val executable: RegularFile) : JavaLauncher {
  override fun getMetadata(): JavaInstallationMetadata = toolchain.metadata

  override fun getExecutablePath(): RegularFile = executable
}
