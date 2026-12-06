plugins {
  id("nikol.multiplatform")
}

kotlin {
  macosArm64 {
    compilations.getByName("main").cinterops {
      create("sandbox") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/sandbox.def"))
      }
    }
    binaries.executable {
      baseName = "nikol-lens-server"
      entryPoint = "io.github.mataku.nikol.lensserver.main"
      // macOS's symbolication reads the dSYM to give a stack trace its lines, and asserts, ending the server, when the sandbox refuses the read.
      binaryOptions["sourceInfoType"] = "noop"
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
