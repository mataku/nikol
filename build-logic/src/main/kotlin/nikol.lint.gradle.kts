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
