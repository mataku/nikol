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
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
  }
}
