plugins {
  id("dev.detekt")
}

detekt {
  config.setFrom(rootProject.layout.projectDirectory.file("lint/detekt.yml"))
  buildUponDefaultConfig = false
}

dependencies {
  detektPlugins(project(":lint:code"))
}

// Lint reads the sources and nothing else: detekt runs its per source set tasks, which resolve no types, so that lintMain needs neither a module's classpath nor a build of the modules it depends on.
// A source file a task writes, such as cli's Version.kt, is a source too: that task runs before detekt, and compiles nothing.
// A rule tells what it looks for by how the code is written, as ForbiddenReferences does from a file's imports; a detekt rule that needs types would not run in these tasks.
// The rules about how declarations are laid out are Konsist tests in lint:architecture, which lintMain runs too.
// The tasks are picked by name, since matching on Task objects would create every task in the module.
// A module that applies this plugin has code, so none of these tasks means that detekt names them otherwise, which must not pass as a lint without findings.
val modulePath = project.path
// The names are read when the task graph is built, after the module declared its targets: read earlier, the list would lack their source sets.
val taskContainer = tasks
fun detektTasks(kind: String) = provider {
  taskContainer.names.filter { it.startsWith("detekt") && it.endsWith("${kind}SourceSet") && !it.startsWith("detektBaseline") }
    .also { check(it.isNotEmpty()) { "No detekt task for the ${kind.lowercase()} code of $modulePath" } }
}

// One baseline for all of a module's main code: an entry names a file and a declaration, not a source set, so that moving a file from jvmMain to commonMain leaves it as it is.
// detekt's baseline tasks write one file per source set; copy what they find into this one.
val mainBaseline = layout.projectDirectory.file("config/detekt-baseline-main.xml")
val sharedConfig = rootProject.layout.projectDirectory.file("lint/detekt.yml")
val testConfig = rootProject.layout.projectDirectory.file("lint/detekt-test.yml")
tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
  if (name.endsWith("MainSourceSet") && mainBaseline.asFile.exists()) baseline.set(mainBaseline)
  // The tests' code gets only the rules lint/detekt-test.yml leaves on, such as SleepCall: the rest are about the app's code.
  if (name.endsWith("TestSourceSet") || name.endsWith("TestFixturesSourceSet")) config.setFrom(sharedConfig, testConfig)
}
// The baseline tasks get the same configs as the tasks whose findings they record, so that a baseline holds what that task reports.
tasks.withType<dev.detekt.gradle.DetektCreateBaselineTask>().configureEach {
  if (name.endsWith("TestSourceSet") || name.endsWith("TestFixturesSourceSet")) config.setFrom(sharedConfig, testConfig)
}

val lintMain = tasks.register("lintMain") {
  group = "verification"
  description = "Runs detekt on the main code, and the checks of the modules' dependencies and of how the code is laid out."
  dependsOn(":checkModules", ":lint:architecture:jvmTest")
  dependsOn(detektTasks("Main"))
}

val lintTest = tasks.register("lintTest") {
  group = "verification"
  description = "Runs detekt on the tests' code with the rules about tests."
  dependsOn(detektTasks("Test"))
  // What a module's tests share with the tests of the modules above it.
  if (pluginManager.hasPlugin("java-test-fixtures")) dependsOn(detektTasks("TestFixtures"))
}

tasks.named("check") { dependsOn(lintMain, lintTest) }
