plugins {
  id("nikol.multiplatform")
  `java-test-fixtures`
}

kotlin {
  jvm()
  macosArm64()
  // For commonTest on a Linux host, which cannot run macosArm64's tests.
  linuxX64()
  sourceSets {
    commonMain.dependencies {
      api(project(":settings-core"))
    }
    jvmMain.dependencies {
      api(project(":terminal:protocol"))
      implementation(project(":platform"))
    }
    // The fixtures start a server, whose helper is one of the native files.
    named("jvmTestFixtures") {
      dependencies { implementation(project(":platform")) }
    }
    commonTest.dependencies {
      implementation(project(":terminal:protocol"))
    }
  }
}

@Suppress("UNCHECKED_CAST")
val nativeNames = rootProject.extra["nikolNativeNames"] as List<String>
val nativeDir = rootProject.extra["nikolNativeDir"] as File

tasks.named<Test>("jvmTest") {
  usesProgram(":terminal:server", "nikol-terminal-server", "nikol.terminalServer")
  // One fork locally, as in app, where the app and agents share the machine.
  maxParallelForks = if (providers.environmentVariable("CI").orNull == "true") Runtime.getRuntime().availableProcessors() else 1
  jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dnikol.native=${nativeDir.absolutePath}")
  inputs.files(nativeNames.map { nativeDir.resolve(it) }).withPropertyName("nativeFiles").withPathSensitivity(PathSensitivity.NONE)
  // A failure's message and cause, which CI shows nowhere else.
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    showStackTraces = false
  }
}
