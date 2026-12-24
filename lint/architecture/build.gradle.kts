plugins {
  id("nikol.multiplatform")
}

// The rules about how declarations are laid out, run by Konsist as tests: which package a file is in, what its imports name, what a composable takes.
// Konsist reads the sources without compiling them, so these need neither the modules' classpaths nor a build of them.
kotlin {
  jvm()
  sourceSets {
    jvmMain.dependencies {
      implementation(libs.konsist)
    }
  }
}

tasks.withType<Test>().configureEach {
  useJUnitPlatform()
  // The tests read every module's Kotlin sources, which Gradle does not know of unless told: without this, a change to them would leave the tests up to date.
  // One tree from the repository's root, so that a file's path holds its module and moving a file to another module runs the tests again;
  // build-logic is a build of its own, not among the subprojects, and Konsist reads it too.
  val sources = rootProject.subprojects.map { "${it.projectDir.relativeTo(rootDir).invariantSeparatorsPath}/src/**/*.kt" } + "build-logic/src/**/*.kt"
  inputs.files(rootProject.fileTree(rootDir) { include(sources) })
    .withPropertyName("checkedSources")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  // InstructionsTest reads these, and which files the repository has: a file renamed anywhere can leave a path behind in them.
  inputs.files(rootProject.fileTree(rootDir) { include("AGENTS.md", "docs/development/*.md", "config/detekt*.yml") })
    .withPropertyName("checkedInstructions")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  // Sorted and without deleted files, which git lists until the deletion is staged. Outside a git checkout only InstructionsTest fails.
  val root = rootDir
  inputs.property(
    "repositoryFiles",
    providers.exec {
      commandLine("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard")
      workingDir = root
      isIgnoreExitValue = true
    }.standardOutput.asText.map { out -> out.split('\u0000').filter { it.isNotEmpty() && root.resolve(it).isFile }.sorted().joinToString("\n") },
  )
}
