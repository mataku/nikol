plugins {
  id("nikol.multiplatform")
}

kotlin {
  macosArm64 {
    binaries.executable {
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
