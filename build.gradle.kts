import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaInstallationMetadata
import org.gradle.jvm.toolchain.JavaLauncher
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
  alias(libs.plugins.kotlinSerialization)
  alias(libs.plugins.licensee)
}

val macosMinimum = "26.0"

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

val nativeArgs = listOf(
  "--enable-native-access=ALL-UNNAMED",
  "-Dnikol.native=${layout.projectDirectory.dir("native").asFile.absolutePath}",
)

// The app reads these files at launch, so a bundle built without them fails only when opened, and `open` reports just "unknown error".
val nativeFiles = listOf("libghostty-vt.1.dylib", "ctty").map { layout.projectDirectory.file("native/$it").asFile }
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

tasks.named<Test>("jvmTest") {
  dependsOn(":cli:linkDebugExecutableMacosArm64")
  systemProperty("nikol.cli", cliForTests.get().asFile.absolutePath)
  maxParallelForks = if (providers.environmentVariable("CI").orNull == "true") Runtime.getRuntime().availableProcessors() else 1
}

tasks.withType<Test>().configureEach {
  jvmArgs(nativeArgs)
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
  dependsOn(":cli:linkReleaseExecutableMacosArm64")
  from(project(":cli").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol.kexe")) {
    rename { "nikol" }
  }
  into(layout.buildDirectory.dir("cli-resources/macos-arm64"))
  filePermissions { unix("rwxr-xr-x") }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
  dependsOn(prepareCliResources)
}

// Compose copies app resources without their mode bits.
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
  val bundled = layout.buildDirectory.file("compose/binaries/main${if (name.startsWith("createRelease")) "-release" else ""}/app/nikol.app/Contents/app/resources/nikol")
  doLast { bundled.get().asFile.setExecutable(true, false) }
}

fun runTool(vararg command: String) {
  val process = ProcessBuilder(*command).redirectErrorStream(true).start()
  val output = process.inputStream.bufferedReader().readText()
  if (process.waitFor() != 0) throw GradleException("${command.first()} failed: $output")
}

// AppKit draws Liquid Glass only for a main executable built against the macOS 26 SDK or later, and jpackage's launcher comes from the JBR build
// with an older SDK. Rebuilding the launcher would mean maintaining a copy of jpackage's; rewriting the recorded versions is enough for AppKit.
// The rewrite breaks the ad-hoc signature, so the bundle is signed again with the same entitlements and hardened runtime.
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
  val app = layout.buildDirectory.dir("compose/binaries/main${if (name.startsWith("createRelease")) "-release" else ""}/app/nikol.app")
  doLast {
    val bundle = app.get().asFile
    val launcher = bundle.resolve("Contents/MacOS/nikol").absolutePath
    val rewritten = "$launcher.vtool"
    runTool("vtool", "-set-build-version", "macos", macosMinimum, macosMinimum, "-replace", "-output", rewritten, launcher)
    Files.move(Path.of(rewritten), Path.of(launcher), StandardCopyOption.REPLACE_EXISTING)
    runTool("codesign", "--force", "--sign", "-", "--options", "runtime", "--preserve-metadata=entitlements,identifier", bundle.absolutePath)
  }
}

compose.desktop {
  application {
    mainClass = "io.github.mataku.nikol.MainKt"
    javaHome = javaToolchains.launcherFor { useJbr() }.get().metadata.installationPath.asFile.absolutePath
    jvmArgs(*nativeArgs.toTypedArray(), "-Xdock:name=Nikol")
    nativeDistributions {
      appResourcesRootDir.set(layout.buildDirectory.dir("cli-resources"))
      macOS {
        // Only the name people see is capitalized; packageName, the bundle ID and file paths stay "nikol".
        dockName = "Nikol"
        minimumSystemVersion = macosMinimum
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
    dependsOn(prepareRunBundle)
    javaLauncher.set(runBundleLauncher)
    setExecutable(runBundle.get().file("Contents/MacOS/nikol").asFile.absolutePath)
  }
}

class RunBundleJavaLauncher(private val toolchain: JavaLauncher, private val executable: RegularFile) : JavaLauncher {
  override fun getMetadata(): JavaInstallationMetadata = toolchain.metadata

  override fun getExecutablePath(): RegularFile = executable
}
