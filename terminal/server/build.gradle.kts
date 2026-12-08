plugins {
  id("nikol.multiplatform")
}

val nativeDir = rootProject.extra["nikolNativeDir"] as File
val slice = nativeDir.resolve("vt/ghostty-vt.xcframework/macos-arm64_x86_64")

kotlin {
  macosArm64 {
    compilations.getByName("main").cinterops {
      create("ghostty") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/ghostty.def"))
        includeDirs(slice.resolve("Headers"))
        extraOpts("-libraryPath", slice.absolutePath)
      }
      create("system") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/system.def"))
      }
    }
    binaries.executable {
      baseName = "nikol-terminal-server"
      entryPoint = "io.github.mataku.nikol.terminal.server.main"
    }
  }
  sourceSets {
    macosArm64Main.dependencies {
      implementation(project(":terminal:protocol"))
    }
  }
}
