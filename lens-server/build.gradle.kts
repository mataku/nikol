plugins {
  id("nikol.multiplatform")
}

kotlin {
  macosArm64 {
    binaries.executable {
      baseName = "nikol-lens-server"
      entryPoint = "io.github.mataku.nikol.lensserver.main"
    }
  }
  sourceSets {
    commonMain.dependencies {
      implementation(project(":lens-core"))
      implementation(project(":lens-server-protocol"))
      implementation(libs.quickjs.kt)
      implementation(libs.kotlinx.coroutines.core)
    }
  }
}
