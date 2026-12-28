plugins {
  id("org.jetbrains.kotlin.plugin.compose")
}

composeCompiler {
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("build-logic/compose-stability.conf"))
  if (providers.gradleProperty("composeReports").isPresent) {
    reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
    metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
  }
}
