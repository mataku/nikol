plugins {
  id("nikol.multiplatform")
}

kotlin {
  jvm()
}

tasks.withType<Test>().configureEach {
  jvmArgs("--enable-native-access=ALL-UNNAMED")
}
