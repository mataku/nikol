import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
}

kotlin {
  jvm()
  // Only compile commonMain and run commonTest: with a JVM target alone, JVM APIs used in commonMain would still build. linuxX64 is for a Linux host, which cannot run macosArm64's tests.
  macosArm64()
  linuxX64()
  browserWasm()
  composeMain()
  sourceSets {
    commonMain.dependencies {
      api(project(":settings-core"))
    }
    named("composeMain").dependencies {
      api(libs.compose.runtime)
      api(libs.compose.foundation)
      api(libs.compose.ui)
    }
    jvmMain.dependencies {
      implementation(project(":platform"))
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
      implementation(project(":test-support"))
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

tasks.withType<Test>().configureEach {
  jvmArgs("--enable-native-access=ALL-UNNAMED")
  // Keeps the test JVM out of the Dock and from taking focus, as in the app's tests.
  systemProperty("apple.awt.UIElement", "true")
}
