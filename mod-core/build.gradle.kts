plugins {
  id("nikol.multiplatform")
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
