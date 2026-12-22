plugins {
  id("nikol.multiplatform")
}

// Compiled in, since a Kotlin/Native program cannot read a file of the repository when it runs: cli/version is where release.yml takes the tag from, so the command and its release cannot name different versions.
val versionFile = layout.projectDirectory.file("version")
val generatedVersion = layout.buildDirectory.dir("generated/version")
val generateVersion = tasks.register("generateVersion") {
  val source = versionFile
  val folder = generatedVersion
  inputs.file(source)
  outputs.dir(folder)
  doLast {
    val version = source.asFile.readText().trimEnd('\n')
    val number = "(0|[1-9][0-9]*)"
    check(Regex("$number\\.$number\\.$number").matches(version)) { "cli/version must hold three numbers such as 1.2.3, not '$version'" }
    // Emptied first: a file left from before a change of the path below would still be compiled, since the whole folder is a source folder.
    folder.get().asFile.deleteRecursively()
    val file = folder.get().file("io/github/mataku/nikol/cli/Version.kt").asFile
    file.parentFile.mkdirs()
    file.writeText("package io.github.mataku.nikol.cli\n\ninternal const val VERSION = \"$version\"\n")
  }
}

kotlin {
  // Linux gets the command for its lints alone, so that a CI checks a config folder without a Mac; the agent commands need Nikol itself.
  listOf(macosArm64(), linuxX64()).forEach { target ->
    target.binaries.executable {
      baseName = "nikol"
      entryPoint = "io.github.mataku.nikol.cli.main"
    }
  }
  sourceSets {
    commonMain {
      kotlin.srcDir(generateVersion)
    }
    commonMain.dependencies {
      implementation(project(":agent-protocol"))
      implementation(project(":lens:core"))
      implementation(project(":settings-core"))
      implementation(libs.quickjs.kt)
      implementation(libs.kotlinx.coroutines.core)
    }
  }
}
