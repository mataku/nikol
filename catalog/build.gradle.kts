import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
}

kotlin {
  browserWasm {
    browser {
      commonWebpackConfig { outputFileName = "catalog.js" }
    }
    binaries.executable()
  }
  sourceSets {
    all { languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop") }
    wasmJsMain.dependencies {
      implementation(project(":ui-core"))
      implementation(project(":mod"))
      implementation(libs.kotlinx.coroutines.core)
    }
  }
}

composeCompiler {
  targetKotlinPlatforms.set(setOf(KotlinPlatformType.wasm))
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
}

// The page draws with the interface font nikol bundles; a browser has no system fonts for Compose to fall back on.
tasks.named<ProcessResources>("wasmJsProcessResources") {
  from(rootProject.file("ui-core/src/jvmMain/resources/fonts")) { into("fonts") }
}
