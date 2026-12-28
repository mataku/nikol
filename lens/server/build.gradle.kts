import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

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
  // Built for the tests alone, which start the debug build.
  linuxX64 {
    compilations.getByName("main").cinterops {
      create("sandbox") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/linux.def"))
      }
    }
    compilations.getByName("test").cinterops {
      create("tries") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/sandboxTries.def"))
      }
    }
    binaries.executable(listOf(NativeBuildType.DEBUG)) {
      baseName = "nikol-lens-server"
      entryPoint = "io.github.mataku.nikol.lens.server.main"
      // A stack trace with lines would read the executable, which the sandbox refuses.
      binaryOptions["sourceInfoType"] = "noop"
    }
  }
  sourceSets {
    // Compiled for each target rather than once in nativeMain, which would need the C calls of both systems made common.
    macosArm64Main {
      kotlin.srcDir("src/posixMain/kotlin")
    }
    linuxX64Main {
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
