plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.kotlinSerialization)
}

kotlin {
  jvm()
  macosArm64()
  browserWasm()
  sourceSets {
    commonMain.dependencies {
      api(libs.kotlinx.serialization.json)
    }
  }
}
