plugins {
  id("nikol.multiplatform")
}

kotlin {
  // Linux gets the command for its lints alone, so that a CI checks a config folder without a Mac; the agent commands need Nikol itself.
  listOf(macosArm64(), linuxX64()).forEach { target ->
    target.binaries.executable {
      baseName = "nikol"
      entryPoint = "io.github.mataku.nikol.cli.main"
    }
  }
  sourceSets {
    commonMain.dependencies {
      implementation(project(":agent-protocol"))
      implementation(project(":lens:core"))
      implementation(project(":settings-core"))
      implementation(libs.quickjs.kt)
      implementation(libs.kotlinx.coroutines.core)
    }
  }
}
