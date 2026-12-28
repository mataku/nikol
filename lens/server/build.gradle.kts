plugins {
  id("nikol.multiplatform")
}

kotlin {
  macosArm64 {
    compilations.getByName("main").cinterops {
      create("sandbox") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/macos.def"))
      }
    }
    binaries.executable {
      baseName = "nikol-lens-server"
      entryPoint = "io.github.mataku.nikol.lens.server.main"
      // macOS's symbolication reads the dSYM to give a stack trace its lines, and asserts, ending the server, when the sandbox refuses the read.
      binaryOptions["sourceInfoType"] = "noop"
    }
  }
  sourceSets {
    // Compiled for each target rather than once in nativeMain, which would need the C calls of both systems made common.
    macosArm64Main {
      kotlin.srcDir("src/posixMain/kotlin")
    }
    commonMain.dependencies {
      implementation(project(":lens:core"))
      implementation(project(":lens:protocol"))
      implementation(libs.quickjs.kt)
      implementation(libs.kotlinx.coroutines.core)
    }
  }
}
