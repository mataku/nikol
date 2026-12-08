plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.kotlinSerialization)
}

kotlin {
  jvm()
  macosArm64()
  sourceSets {
    commonMain.dependencies {
      api(libs.kotlinx.serialization.json)
    }
  }
}
