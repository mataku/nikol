plugins {
  id("nikol.multiplatform")
}

kotlin {
  jvm()
  sourceSets {
    jvmTest.dependencies {
      implementation(project(":test-support"))
    }
  }
}

tasks.withType<Test>().configureEach {
  jvmArgs("--enable-native-access=ALL-UNNAMED")
}
