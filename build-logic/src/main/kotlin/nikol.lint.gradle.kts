plugins {
  id("dev.detekt")
}

detekt {
  config.setFrom(rootProject.layout.projectDirectory.file("config/detekt.yml"))
  buildUponDefaultConfig = false
  baseline = layout.projectDirectory.file("config/detekt-baseline.xml").asFile
}

dependencies {
  detektPlugins(project(":lint"))
}

// The code uses `val _ =` to drop a result, which Kotlin 2.5 allows by default but the compiler inside detekt 2.0.0-alpha.7 treats as experimental.
// Without the flag, detekt reports each such line as a compiler error and analyses those files with less type information, so rules that need it can miss findings there.
// Drop the flag once detekt's own compiler is 2.5 or later.
tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
  freeCompilerArgs.add("-XXLanguage:+UnnamedLocalVariables")
}

// The plain detekt task reads only src/main/kotlin, which a multiplatform module does not have.
// detektMainJvm also runs the rules that need type resolution, such as ForbiddenApi; detekt makes it only for a JVM target, so a module without one gets the source set tasks of its main code instead.
// Not named detektMain, which detekt itself registers in a module with the Kotlin JVM plugin.
// The tasks are picked by name, since matching on Task objects would create every task in the module.
val lintMain = tasks.register("lintMain") {
  group = "verification"
  description = "Runs detekt on the main code, with type resolution where the module has a JVM target."
  val names = tasks.names
  dependsOn(
    provider {
      if ("detektMainJvm" in names) {
        listOf("detektMainJvm")
      } else {
        names.filter { it.startsWith("detekt") && it.endsWith("MainSourceSet") && !it.startsWith("detektBaseline") }
      }
    },
  )
}

tasks.named("check") { dependsOn(lintMain) }
