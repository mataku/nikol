plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.kotlinSerialization)
}

kotlin {
  jvm()
  macosArm64()
  sourceSets {
    commonMain.dependencies {
      api(project(":mod-core"))
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
    }
    jvmMain.dependencies {
      implementation(project(":os-bridge"))
      implementation(libs.quickjs.kt)
    }
  }
}

// Some tests check the mod guide, the examples and the agent skill against each other, all in the repository's root.
tasks.withType<Test>().configureEach {
  workingDir = rootDir
  jvmArgs("--enable-native-access=ALL-UNNAMED")
  for (folder in listOf("docs/mods", "examples/mods", "plugins/nikol")) {
    inputs.dir(rootDir.resolve(folder)).withPropertyName(folder).withPathSensitivity(PathSensitivity.RELATIVE)
  }
}
