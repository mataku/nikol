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
