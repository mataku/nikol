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
  }
}

tasks.withType<Test>().configureEach {
  // Not java.awt.headless, which would fail the tests that build AWT components; this only keeps the test JVM out of the Dock and from taking focus.
  systemProperty("apple.awt.UIElement", "true")
}
