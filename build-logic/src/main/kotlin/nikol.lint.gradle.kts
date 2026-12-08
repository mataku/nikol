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

// detektMainJvm reports "compiler errors" for each expect in composeMain and its actual in jvmMain (MacTooltip, openLensLink, LensMenuArea): detekt 2.0.0-alpha.7 analyses all of a target's source sets as one module, which has no place for composeMain refining into jvmMain, and no flag changes that.
// The errors stay on those declarations and rules that need types still report in both files, so the message is left as it is rather than the code giving up expect/actual for the tool.
// The plain detekt task reads only src/main/kotlin, which a multiplatform module does not have.
// detektMainJvm also runs the rules that need type resolution, such as ForbiddenApi; detekt makes it only for a JVM target, so a module without one gets the source set tasks of its main code instead.
// Not named detektMain, which detekt itself registers in a module with the Kotlin JVM plugin.
// The tasks are picked by name, since matching on Task objects would create every task in the module.
val lintMain = tasks.register("lintMain") {
  group = "verification"
  description = "Runs detekt on the main code, with type resolution where the module has a JVM target, and checks the modules' dependencies."
  val names = tasks.names
  dependsOn(":checkModules")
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

// ModulePackage (lint/) needs the module's Gradle path, which detekt does not know, so each module's detekt reads it from a config of its own laid over the shared ones.
val modulePath = project.path
val writeModuleConfig = tasks.register("writeDetektModuleConfig") {
  val output = layout.buildDirectory.file("detekt/module.yml")
  inputs.property("module", modulePath)
  outputs.file(output)
  doLast { output.get().asFile.writeText("nikol:\n  ModulePackage:\n    module: '$modulePath'\n") }
}

// The tests' code gets only the rules config/detekt-test.yml leaves on, such as SleepCall: the rest are about the app's code, and a test may start a process or use the toolkit directly.
// The baseline tasks get the same configs as the tasks whose findings they record, so that a baseline holds what that task reports.
val testTasks = setOf("detektTestJvm", "detektBaselineTestJvm")
fun isTestTask(name: String) = name in testTasks || name.endsWith("TestSourceSet")
val sharedConfig = rootProject.layout.projectDirectory.file("config/detekt.yml")
val testConfig = rootProject.layout.projectDirectory.file("config/detekt-test.yml")
tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
  if (isTestTask(name)) config.setFrom(sharedConfig, testConfig)
  config.from(writeModuleConfig)
}
tasks.withType<dev.detekt.gradle.DetektCreateBaselineTask>().configureEach {
  if (isTestTask(name)) config.setFrom(sharedConfig, testConfig)
  config.from(writeModuleConfig)
}

val lintTest = tasks.register("lintTest") {
  group = "verification"
  description = "Runs detekt on the tests' code with the rules about tests, with type resolution where the module has a JVM target."
  val names = tasks.names
  dependsOn(
    provider {
      if ("detektTestJvm" in names) {
        listOf("detektTestJvm")
      } else {
        names.filter { it.startsWith("detekt") && it.endsWith("TestSourceSet") && !it.startsWith("detektBaseline") }
      }
    },
  )
}

tasks.named("check") { dependsOn(lintMain, lintTest) }
