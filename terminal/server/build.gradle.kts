plugins {
  id("nikol.multiplatform")
}

val nativeDir = rootProject.extra["nikolNativeDir"] as File
val slice = nativeDir.resolve("vt/ghostty-vt.xcframework/macos-arm64_x86_64")
val interop = project.file("src/nativeInterop/cinterop")

kotlin {
  macosArm64 {
    compilations.getByName("main").cinterops {
      create("ghostty") {
        definitionFile.set(interop.resolve("ghostty.def"))
        includeDirs(slice.resolve("Headers"))
        extraOpts("-libraryPath", slice.absolutePath)
      }
      create("system") {
        definitionFile.set(interop.resolve("macos.def"))
        includeDirs(interop)
      }
    }
    binaries.executable {
      baseName = "nikol-terminal-server"
      entryPoint = "io.github.mataku.nikol.terminal.server.main"
    }
  }
  sourceSets {
    // Compiled for each target rather than once in nativeMain, which would need the C calls of both systems made common.
    macosArm64Main {
      kotlin.srcDir("src/posixMain/kotlin")
      dependencies {
        implementation(project(":terminal:protocol"))
      }
    }
    macosArm64Test {
      kotlin.srcDir("src/posixTest/kotlin")
    }
  }
}
