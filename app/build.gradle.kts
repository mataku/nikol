import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaInstallationMetadata
import org.gradle.jvm.toolchain.JavaLauncher
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.nio.file.Files
import java.nio.file.Path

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
  // Only compile commonMain and run commonTest: with a JVM target alone, JVM APIs used in commonMain would still build. linuxX64 is for a Linux host, which cannot run macosArm64's tests.
  macosArm64()
  linuxX64()
  sourceSets {
    commonMain.dependencies {
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
      implementation(project(":agent-protocol"))
      implementation(project(":lens:core"))
      implementation(project(":lens:runtime"))
      implementation(project(":settings-core"))
      implementation(project(":terminal:protocol"))
      implementation(project(":ui-core"))
    }
    jvmMain.configure { resources.srcDir(artifactLicenses) }
    jvmMain.dependencies {
      implementation(libs.compose.runtime)
      implementation(libs.compose.foundation)
      implementation(libs.compose.ui)
      implementation(libs.compose.components.resources)
      implementation(libs.kotlinx.coroutines.swing)
      implementation(libs.jbr.api)
      implementation(project(":platform"))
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
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
  if (providers.gradleProperty("composeReports").isPresent) {
    reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
    metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
  }
}

@Suppress("UNCHECKED_CAST")
val nativeNames = rootProject.extra["nikolNativeNames"] as List<String>
val nativeDir = rootProject.extra["nikolNativeDir"] as File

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
val terminalServerForTests = project(":terminal:server").layout.buildDirectory.file("bin/macosArm64/debugExecutable/nikol-terminal-server.kexe")
val lensServerForTests = project(":lens:server").layout.buildDirectory.file("bin/macosArm64/debugExecutable/nikol-lens-server.kexe")

tasks.named<Test>("jvmTest") {
  dependsOn(":cli:linkDebugExecutableMacosArm64", ":terminal:server:linkDebugExecutableMacosArm64", ":lens:server:linkDebugExecutableMacosArm64")
  systemProperty("nikol.cli", cliForTests.get().asFile.absolutePath)
  systemProperty("nikol.terminalServer", terminalServerForTests.get().asFile.absolutePath)
  systemProperty("nikol.lensServer", lensServerForTests.get().asFile.absolutePath)
  // The paths alone reach the inputs through the system properties; without the files, a cached result would stand for a command or a server that has since changed.
  inputs.file(cliForTests).withPropertyName("cli").withPathSensitivity(PathSensitivity.NONE)
  inputs.file(terminalServerForTests).withPropertyName("terminalServer").withPathSensitivity(PathSensitivity.NONE)
  inputs.file(lensServerForTests).withPropertyName("lensServer").withPathSensitivity(PathSensitivity.NONE)
  maxParallelForks = if (providers.environmentVariable("CI").orNull == "true") Runtime.getRuntime().availableProcessors() else 1
  // Some tests run the example lenses, which sit in the repository's root.
  workingDir = rootDir
  inputs.dir(rootDir.resolve("examples/lenses")).withPropertyName("examples/lenses").withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.withType<Test>().configureEach {
  jvmArgs(nativeArgs(nativeDir))
  // The path alone is an input through jvmArgs; the files are too, so that rebuilding them, here or in the main checkout, runs the tests again.
  inputs.files(nativeNames.map { nativeDir.resolve(it) }).withPropertyName("nativeFiles").withPathSensitivity(PathSensitivity.NONE)
  testLogging {
    events("failed")
    exceptionFormat = TestExceptionFormat.FULL
    showStackTraces = false
  }
  providers.gradleProperty("shots").orNull?.let { systemProperty("nikol.shots", it) }
}

val prepareCliResources = tasks.register<Sync>("prepareCliResources") {
  dependsOn(":cli:linkReleaseExecutableMacosArm64", ":terminal:server:linkReleaseExecutableMacosArm64", ":lens:server:linkReleaseExecutableMacosArm64")
  from(project(":cli").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol.kexe")) {
    rename { "nikol" }
  }
  from(project(":terminal:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe")) {
    rename { "nikol-terminal-server" }
  }
  from(project(":lens:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-lens-server.kexe")) {
    rename { "nikol-lens-server" }
  }
  into(layout.buildDirectory.dir("cli-resources/macos-arm64"))
  filePermissions { unix("rwxr-xr-x") }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
  dependsOn(prepareCliResources)
}

// Compose copies app resources without their mode bits, so the task that copies them sets them again.
// Not on createDistributable, the task that depends on it: Gradle compares outputs by content and not by mode, so after the copy reran it found nothing changed and skipped the fix,
// which left the shipped nikol command, terminal server and lens server unable to run.
val shippedExecutables = listOf("nikol", "nikol-terminal-server", "nikol-lens-server")

fun shippedResources(release: Boolean) = layout.buildDirectory.dir("compose/binaries/main${if (release) "-release" else ""}/app/Nikol.app/Contents/app/resources")

tasks.matching { it.name in setOf("createDistributableImpl", "createReleaseDistributableImpl") }.configureEach {
  val resources = shippedResources(name.startsWith("createRelease"))
  doLast { shippedExecutables.forEach { resources.get().file(it).asFile.setExecutable(true, false) } }
}

// Run after every build of the app, and never skipped, since it declares no outputs: a shipped program that cannot run fails silently in the app,
// which falls back to running terminals itself and lenses in the app, and leaves the linked nikol command broken.
for ((check, built) in listOf("checkShippedExecutables" to "createDistributable", "checkShippedReleaseExecutables" to "createReleaseDistributable")) {
  val resources = shippedResources(built.startsWith("createRelease"))
  val verify = tasks.register(check) {
    description = "Fails when a program shipped in the app's resources is missing or cannot be run."
    doLast {
      val broken = shippedExecutables.filterNot { resources.get().file(it).asFile.let { file -> file.isFile && file.canExecute() } }
      if (broken.isNotEmpty()) throw GradleException("not executable in ${resources.get().asFile}: ${broken.joinToString()}")
    }
  }
  tasks.matching { it.name == built }.configureEach { finalizedBy(verify) }
}

compose.desktop {
  application {
    mainClass = "io.github.mataku.nikol.app.MainKt"
    javaHome = javaToolchains.launcherFor { useJbr() }.get().metadata.installationPath.asFile.absolutePath
    jvmArgs(*nativeArgs(nativeDir).toTypedArray(), "-Xdock:name=Nikol")
    nativeDistributions {
      // Not the project's name, app, which the bundle would otherwise take.
      // Capitalized, since launchers such as Raycast list an app by its bundle's file name rather than by CFBundleName.
      packageName = "Nikol"
      appResourcesRootDir.set(layout.buildDirectory.dir("cli-resources"))
      macOS {
        // Kept lowercase as before, so that macOS keeps the permissions it gave the app.
        bundleID = "io.github.mataku.nikol"
        minimumSystemVersion = "26.0"
        iconFile.set(rootProject.file("packaging/nikol.icns"))
      }
    }
  }
}

// The Dock labels a bare java process "java", shows the Java icon and ignores -Xdock:name, so run starts the JBR through a symlink inside a minimal .app.
// macOS then reads that bundle's Info.plist for the name and the icon, while the real JBR still runs.
// A renamed copy of java would not help, because the launcher re-execs JAVA_HOME/bin/java; runDistributable would, but it runs jpackage on every launch.
val runBundle = layout.buildDirectory.dir("run-bundle/Nikol.app")
val prepareRunBundle = tasks.register("prepareRunBundle") {
  val javaExecutable = javaToolchains.launcherFor { useJbr() }.get().executablePath.asFile.absolutePath
  val iconFile = rootProject.file("packaging/nikol.icns")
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

// The benchmark's copy of the server, for the reason the memory watch has its own below: scripts/bench/ci.sh quits without keeping programs,
// and with run's server it would end the programs a run of the same checkout kept after Quit.
val benchTerminalServer = tasks.register<Copy>("benchTerminalServer") {
  dependsOn(":terminal:server:linkReleaseExecutableMacosArm64")
  from(project(":terminal:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe"))
  into(layout.buildDirectory.dir("bench"))
}

// Set after evaluation, because the Compose plugin points run at the JBR java while it configures the application.
afterEvaluate {
  tasks.named<JavaExec>("run") {
    dependsOn(prepareRunBundle, ":terminal:server:linkReleaseExecutableMacosArm64", ":lens:server:linkReleaseExecutableMacosArm64")
    systemProperty("nikol.lensServer", project(":lens:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-lens-server.kexe").get().asFile.absolutePath)
    when {
      providers.gradleProperty("noTerminalServer").isPresent -> Unit
      providers.gradleProperty("benchTerminalServer").isPresent -> {
        dependsOn(benchTerminalServer)
        systemProperty("nikol.terminalServer", layout.buildDirectory.file("bench/nikol-terminal-server.kexe").get().asFile.absolutePath)
      }
      else -> systemProperty("nikol.terminalServer", project(":terminal:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe").get().asFile.absolutePath)
    }
    // Only a development run lets Safari's Web Inspector open the lens web views; the packaged app leaves them closed.
    systemProperty("nikol.webview.inspectable", "true")
    javaLauncher.set(runBundleLauncher)
    setExecutable(runBundle.get().file("Contents/MacOS/nikol").asFile.absolutePath)
  }
}

// The scenes and their scripted terminals sit with the tests, so that none of them ships in the app; scripts/doc-shots.sh runs one scene at a time.
tasks.register<JavaExec>("runDocShots") {
  val test = kotlin.jvm().compilations.getByName("test")
  dependsOn(prepareRunBundle, ":lens:server:linkReleaseExecutableMacosArm64")
  classpath(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.app.docshots.DocShotsKt")
  // The scenes show the example lenses, which run in the lens server as the user's lenses do.
  systemProperty("nikol.lensServer", project(":lens:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-lens-server.kexe").get().asFile.absolutePath)
  jvmArgs(nativeArgs(nativeDir))
  javaLauncher.set(runBundleLauncher)
  // The example lenses sit in the repository's root.
  workingDir = rootDir
}

// A copy of its own, since the server's folder follows the executable's path (TerminalServers.folder):
// with run's executable, the watch would measure, and its script then end, the programs a run of the same checkout kept after Quit.
val memoryWatchTerminalServer = tasks.register<Copy>("memoryWatchTerminalServer") {
  dependsOn(":terminal:server:linkReleaseExecutableMacosArm64")
  from(project(":terminal:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-terminal-server.kexe"))
  into(layout.buildDirectory.dir("memory-watch"))
}

// With the test classes, so that the watch does not ship in the app; scripts/memory/run.sh runs it.
tasks.register<JavaExec>("runMemoryWatch") {
  val test = kotlin.jvm().compilations.getByName("test")
  dependsOn(prepareRunBundle, memoryWatchTerminalServer, ":lens:server:linkReleaseExecutableMacosArm64")
  classpath(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.app.memorywatch.MemoryWatchKt")
  systemProperty("nikol.lensServer", project(":lens:server").layout.buildDirectory.file("bin/macosArm64/releaseExecutable/nikol-lens-server.kexe").get().asFile.absolutePath)
  systemProperty("nikol.terminalServer", layout.buildDirectory.file("memory-watch/nikol-terminal-server.kexe").get().asFile.absolutePath)
  jvmArgs(nativeArgs(nativeDir))
  javaLauncher.set(runBundleLauncher)
}

// The benchmark's input and its check, with the test classes as the memory watch is: scripts/memory/run.sh writes the files, and AGENTS.md says when to check.
tasks.register<JavaExec>("writeBenchFiles") {
  val test = kotlin.jvm().compilations.getByName("test")
  workingDir = rootDir
  // Each write is a string of 2,000 lines dropped at once; without a cap the JVM let them pile up to 400 MB before collecting.
  maxHeapSize = "64m"
  classpath(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.app.bench.BenchFilesKt")
}

tasks.register<JavaExec>("checkBench") {
  val test = kotlin.jvm().compilations.getByName("test")
  workingDir = rootDir
  classpath(test.output.allOutputs, test.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.app.bench.BenchCheckKt")
  // For CI, whose runner is not the machine the limits are for: the check is shown, and a limit that is over does not fail the build.
  isIgnoreExitValue = providers.gradleProperty("benchReportOnly").isPresent
}

class RunBundleJavaLauncher(private val toolchain: JavaLauncher, private val executable: RegularFile) : JavaLauncher {
  override fun getMetadata(): JavaInstallationMetadata = toolchain.metadata

  override fun getExecutablePath(): RegularFile = executable
}
