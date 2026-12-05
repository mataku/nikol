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
  browserWasm()
  composeMain()
  sourceSets {
    commonMain.dependencies {
      api(project(":lens-core"))
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
      implementation(libs.markdown)
    }
    named("composeMain").dependencies {
      implementation(project(":ui-core"))
      implementation(libs.compose.components.resources)
    }
    jvmMain.dependencies {
      implementation(project(":os-bridge"))
      implementation(libs.quickjs.kt)
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
      implementation(compose.desktop.currentOs)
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
  jvmArgs("--enable-native-access=ALL-UNNAMED")
  for (folder in listOf("docs/lenses", "examples/lenses", "plugins/nikol", "catalog/src/wasmJsMain/resources/examples")) {
    inputs.dir(rootDir.resolve(folder)).withPropertyName(folder).withPathSensitivity(PathSensitivity.RELATIVE)
  }
  inputs.file(rootDir.resolve("app/src/jvmMain/resources/icon/nikol.png")).withPropertyName("appIcon").withPathSensitivity(PathSensitivity.NONE)
}
