plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.kotlinSerialization)
}

kotlin {
  jvm()
  macosArm64()
  // For the nikol command's Linux build, which lints a config folder on CI (docs/development/tooling.md, "The nikol command on Linux").
  linuxX64()
  browserWasm()
  sourceSets {
    commonMain.dependencies {
      api(libs.kotlinx.serialization.json)
    }
  }
}
