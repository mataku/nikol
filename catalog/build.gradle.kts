import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  id("nikol.multiplatform")
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
  alias(libs.plugins.licensee)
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

licensee {
  allow("Apache-2.0")
}

composeCompiler {
  targetKotlinPlatforms.set(setOf(KotlinPlatformType.wasm))
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
}

// What the page ships besides the libraries licensee finds: Skia inside skiko's wasm, the bundled font and the sources of the built-in themes' colors.
// Taken from the app's list by name rather than written again here, so that a version updated there is updated on the page too.
val shippedNative = listOf("Skia", "Figtree", "Primer Primitives", "GitHub VS Code Theme", "iTerm2-Color-Schemes")
val appAcknowledgements = rootProject.layout.projectDirectory.dir("app/src/jvmMain/resources/acknowledgements")
val licenseeReport = layout.buildDirectory.file("reports/licensee/wasmJs/artifacts.json")
val acknowledgements = layout.buildDirectory.dir("acknowledgements")

val catalogAcknowledgements = tasks.register("catalogAcknowledgements") {
  dependsOn("licenseeWasmJs")
  inputs.dir(appAcknowledgements)
  inputs.file(licenseeReport)
  outputs.dir(acknowledgements)
  val names = shippedNative
  doLast {
    val from = appAcknowledgements.asFile
    val into = acknowledgements.get().asFile
    into.deleteRecursively()
    @Suppress("UNCHECKED_CAST")
    val native = (JsonSlurper().parse(from.resolve("native.json")) as List<Map<String, Any>>).filter { it["name"] in names }
    check(native.size == names.size) { "The app's native.json lacks one of $names" }
    into.resolve("native.json").apply { parentFile.mkdirs() }.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(native)))
    licenseeReport.get().asFile.copyTo(into.resolve("artifacts.json"))
    @Suppress("UNCHECKED_CAST")
    val texts = native.flatMap { it["texts"] as List<String> } + "texts/Apache-2.0.txt"
    for (text in texts.distinct()) from.resolve(text).copyTo(into.resolve(text))
  }
}

// The page draws with the interface font nikol bundles; a browser has no system fonts for Compose to fall back on.
tasks.named<ProcessResources>("wasmJsProcessResources") {
  from(rootProject.file("ui-core/src/jvmMain/resources/fonts")) { into("fonts") }
  from(catalogAcknowledgements) { into("acknowledgements") }
}
