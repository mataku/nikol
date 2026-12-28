plugins {
  id("nikol.multiplatform")
}

val nativeDir = rootProject.extra["nikolNativeDir"] as File
val slice = nativeDir.resolve("vt/ghostty-vt.xcframework/macos-arm64_x86_64")
// Compiled only on Linux, where only the tests run it: scripts/build-native.sh builds the library it links there alone.
val onLinux = System.getProperty("os.name") == "Linux"
val linuxLibrary by lazy {
  val lines = rootProject.file("scripts/build-native.sh").readLines()
  fun value(name: String) = lines.first { it.startsWith("$name=") }.substringAfter("=").trim('"')
  nativeDir.resolve("vt").resolve(value("LINUX_SLICE").replace("\$VERSION", value("VERSION")))
}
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
  if (onLinux) {
    linuxX64 {
      compilations.getByName("main").cinterops {
        create("ghostty") {
          definitionFile.set(interop.resolve("ghostty.def"))
          includeDirs(linuxLibrary.resolve("include"))
          extraOpts("-libraryPath", linuxLibrary.resolve("lib").absolutePath)
        }
        create("system") {
          definitionFile.set(interop.resolve("linux.def"))
          includeDirs(interop)
        }
      }
      compilations.getByName("test").cinterops {
        create("tries") {
          definitionFile.set(interop.resolve("peerTries.def"))
        }
      }
      binaries.all {
        // libghostty-vt opens shared memory, which the old glibc it is linked against keeps in a library of its own.
        linkerOpts("-lrt")
      }
      binaries.executable {
        baseName = "nikol-terminal-server"
        entryPoint = "io.github.mataku.nikol.terminal.server.main"
      }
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
    if (onLinux) {
      named("linuxX64Main") {
        kotlin.srcDir("src/posixMain/kotlin")
        dependencies {
          implementation(project(":terminal:protocol"))
        }
      }
      named("linuxX64Test") {
        kotlin.srcDir("src/posixTest/kotlin")
      }
    }
  }
}
