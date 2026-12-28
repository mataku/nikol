plugins {
  id("org.jetbrains.kotlin.multiplatform")
  id("nikol.lint")
}

val libs = the<VersionCatalogsExtension>().named("libs")

kotlin {
  jvmToolchain { useJbr() }
  compilerOptions {
    allWarningsAsErrors.set(true)
  }
  sourceSets {
    commonTest.dependencies {
      implementation(libs.findLibrary("kotlin-test").get())
    }
    // For Path.deleteRecursively, which the tests clean up with: LinkFollowingDelete (lint/code) forbids the one on File.
    matching { it.name == "jvmTest" }.configureEach {
      languageSettings.optIn("kotlin.io.path.ExperimentalPathApi")
    }
  }
}

tasks.withType<AbstractTestTask>().configureEach {
  addTestListener(TestDuration(path, logger))
}

tasks.withType<Test>().configureEach {
  useJUnitPlatform()
  // Not java.awt.headless, which would fail the tests that build AWT components; this only keeps the test JVM out of the Dock and from taking focus.
  systemProperty("apple.awt.UIElement", "true")
  // Tests such as the sandbox and peer checks depend on how macOS behaves, so a cached result from another version of it must not stand in for a run.
  inputs.property("osVersion", providers.systemProperty("os.version"))
}
