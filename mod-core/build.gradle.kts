plugins {
  id("nikol.multiplatform")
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
