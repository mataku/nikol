import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.kotlinSerialization)
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
}

kotlin {
  jvm()
  macosArm64()
  // For commonTest on a Linux host, which cannot run macosArm64's tests.
  linuxX64()
  browserWasm()
  composeMain()
  sourceSets {
    commonMain.dependencies {
      api(project(":lens:core"))
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
      implementation(libs.markdown)
    }
    named("composeMain").dependencies {
      implementation(project(":ui-core"))
      implementation(libs.compose.components.resources)
    }
    jvmMain.dependencies {
      implementation(project(":platform"))
      implementation(project(":lens:protocol"))
      implementation(libs.quickjs.kt)
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
      implementation(libs.roborazzi.compose.desktop)
    }
  }
}

composeCompiler {
  targetKotlinPlatforms.set(setOf(KotlinPlatformType.jvm, KotlinPlatformType.wasm))
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
  if (providers.gradleProperty("composeReports").isPresent) {
    reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
    metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
  }
}

// Some tests check the lens guide, the examples and the agent skill against each other, all in the repository's root.
tasks.withType<Test>().configureEach {
  workingDir = rootDir
  // A failure's message and cause, which CI shows nowhere else.
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    showStackTraces = false
  }
  jvmArgs("--enable-native-access=ALL-UNNAMED")
  for (folder in listOf("docs/lenses", "examples/lenses", "examples/actions", "plugins/nikol", "site/src/wasmJsMain/resources/examples")) {
    inputs.dir(rootDir.resolve(folder)).withPropertyName(folder).withPathSensitivity(PathSensitivity.RELATIVE)
  }
  inputs.file(rootDir.resolve("app/src/jvmMain/resources/icon/nikol.png")).withPropertyName("appIcon").withPathSensitivity(PathSensitivity.NONE)
}

// Golden tests run in a task of their own, so that CI runs them apart from the other tests, and compare unless asked to record, so that they fail on a changed look rather than pass without looking.
// The paths are relative to the tests' working folder, the repository's root, so that the system properties, part of the build cache key, are the same in every checkout.
val goldenPackage = "io.github.mataku.nikol.lens.runtime.ui.golden.*"
val recordGoldens = providers.gradleProperty("roborazzi.test.record").map { it.toBoolean() }.orElse(false)
val jvmTest = tasks.named<Test>("jvmTest") {
  filter.excludeTestsMatching(goldenPackage)
  // One fork locally, as in app, where the app and agents share the machine.
  maxParallelForks = if (providers.environmentVariable("CI").orNull == "true") Runtime.getRuntime().availableProcessors() else 1
}
val goldenTest = tasks.register<Test>("goldenTest") {
  description = "Compares the lens components with their pictures in src/jvmTest/snapshots, or records them with -Proborazzi.test.record=true."
  group = "verification"
  testClassesDirs = jvmTest.get().testClassesDirs
  classpath = jvmTest.get().classpath
  filter.includeTestsMatching(goldenPackage)
  // Fonts are drawn differently on another system, so its pictures would neither match nor be ones to record.
  val mac = providers.systemProperty("os.name").map { it.startsWith("Mac") }
  onlyIf("the pictures are drawn on macOS") { mac.get() }
  val record = recordGoldens.get()
  val module = projectDir.relativeTo(rootDir).path
  systemProperty("roborazzi.test.record", record)
  systemProperty("roborazzi.test.verify", !record)
  systemProperty("nikol.goldens", "$module/src/jvmTest/snapshots")
  systemProperty("roborazzi.output.dir", "$module/build/outputs/roborazzi")
  systemProperty("roborazzi.compare.output.dir", "$module/build/outputs/roborazzi")
  systemProperty("roborazzi.result.dir", "$module/build/test-results/roborazzi")
  if (record) {
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("records the goldens, which are not its outputs") { true }
  } else {
    inputs.dir("src/jvmTest/snapshots").withPropertyName("goldens").withPathSensitivity(PathSensitivity.RELATIVE)
  }
}
tasks.named("check") { dependsOn(goldenTest) }

// The lens server the engine tests start; built in debug, as the terminal server is for the app's tests.
val lensServer = project(":lens:server").layout.buildDirectory.file("bin/macosArm64/debugExecutable/nikol-lens-server.kexe")
jvmTest.configure {
  dependsOn(":lens:server:linkDebugExecutableMacosArm64")
  systemProperty("nikol.lensServer", lensServer.get().asFile.absolutePath)
  inputs.file(lensServer).withPropertyName("lensServer").withPathSensitivity(PathSensitivity.NONE)
  // CatalogExamplesTest checks that each example has its pictures, so a run that records them does so first.
  mustRunAfter(goldenTest)
  inputs.dir("src/jvmTest/snapshots").withPropertyName("goldens").withPathSensitivity(PathSensitivity.RELATIVE)
}
