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
      implementation(project(":lens"))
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

// What the page ships besides the libraries licensee finds, in two lists.
// Shared with the app, and taken from its list by name so that a version updated there is updated on the page too: the libraries inside skiko's wasm that the app's skiko has as well, the bundled font and the sources of the built-in themes' colors.
// The page's own list (catalog/acknowledgements/native.json) holds what only the wasm build of skiko carries, such as FreeType and Emscripten's runtime.
val sharedNative = listOf(
  "Skia", "ICU", "HarfBuzz", "libjpeg-turbo", "libpng", "Expat", "zlib", "libwebp", "Wuffs (Skia)",
  "Figtree", "Primer Primitives", "GitHub VS Code Theme", "iTerm2-Color-Schemes",
)
val appAcknowledgements = rootProject.layout.projectDirectory.dir("app/src/jvmMain/resources/acknowledgements")
val pageAcknowledgements = layout.projectDirectory.dir("acknowledgements")
val licenseeReport = layout.buildDirectory.file("reports/licensee/wasmJs/artifacts.json")
val acknowledgements = layout.buildDirectory.dir("acknowledgements")

val catalogAcknowledgements = tasks.register("catalogAcknowledgements") {
  dependsOn("licenseeWasmJs")
  inputs.dir(appAcknowledgements)
  inputs.dir(pageAcknowledgements)
  inputs.file(licenseeReport)
  outputs.dir(acknowledgements)
  val names = sharedNative
  doLast {
    val app = appAcknowledgements.asFile
    val page = pageAcknowledgements.asFile
    val into = acknowledgements.get().asFile
    into.deleteRecursively()
    @Suppress("UNCHECKED_CAST")
    fun entries(folder: File) = JsonSlurper().parse(folder.resolve("native.json")) as List<Map<String, Any>>
    val shared = entries(app).filter { it["name"] in names }
    check(shared.size == names.size) { "The app's native.json lacks one of $names" }
    val own = entries(page)
    into.resolve("native.json").apply { parentFile.mkdirs() }.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(shared + own)))
    licenseeReport.get().asFile.copyTo(into.resolve("artifacts.json"))
    @Suppress("UNCHECKED_CAST")
    fun texts(list: List<Map<String, Any>>) = list.flatMap { it["texts"] as List<String> }.distinct()
    for (text in texts(shared) + "texts/Apache-2.0.txt") app.resolve(text).copyTo(into.resolve(text))
    for (text in texts(own)) page.resolve(text).copyTo(into.resolve(text))
  }
}

// The page draws with the interface font nikol bundles; a browser has no system fonts for Compose to fall back on.
tasks.named<ProcessResources>("wasmJsProcessResources") {
  from(rootProject.file("ui-core/src/jvmMain/resources/fonts")) { into("fonts") }
  from(catalogAcknowledgements) { into("acknowledgements") }
}
