plugins {
  id("nikol.multiplatform")
}

kotlin {
  jvm()
  sourceSets {
    jvmMain.dependencies {
      // JUnit comes with it, at the version the tests run on.
      implementation(libs.kotlin.test.junit)
    }
  }
}
