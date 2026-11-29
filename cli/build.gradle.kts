plugins {
  alias(libs.plugins.kotlinMultiplatform)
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
      implementation(project(":protocol"))
      implementation(project(":mod-core"))
      implementation(project(":settings-core"))
      implementation(libs.quickjs.kt)
      implementation(libs.kotlinx.coroutines.core)
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
  }
}
