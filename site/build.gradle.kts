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
  // The JVM side renders the Markdown pages at build time; the browser side is the lens component catalog.
  jvm()
  browserWasm {
    browser {
      commonWebpackConfig { outputFileName = "catalog.js" }
    }
    binaries.executable()
  }
  sourceSets {
    jvmMain.dependencies {
      implementation(project(":settings-core"))
      implementation(libs.markdown)
    }
    wasmJsMain {
      languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
      dependencies {
        implementation(project(":ui-core"))
        implementation(project(":lens"))
        implementation(libs.kotlinx.coroutines.core)
      }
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

// What the catalog ships besides the libraries licensee finds, in two lists.
// Shared with the app, and taken from its list by name so that a version updated there is updated on the page too: the libraries inside skiko's wasm that the app's skiko has as well, the bundled font and the sources of the built-in themes' colors.
// The page's own list (site/acknowledgements/native.json) holds what only the wasm build of skiko carries, such as FreeType and Emscripten's runtime.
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
  // The app icon, also for the top page, which links lens/favicon.svg.
  // The PNG is for browsers that do not take an SVG favicon and for the home screen icon.
  from(rootProject.file("packaging/nikol.svg")) { rename { "favicon.svg" } }
  from(rootProject.file("app/src/jvmMain/resources/icon/nikol.png")) { rename { "favicon.png" } }
}

// A test renders the repository's own README and checks that each link and picture leads to a file of the repository.
// Those files are not inputs Gradle could list, so a cached result would miss a link broken by moving one; the tests are cheap enough to run every time.
tasks.withType<Test>().configureEach {
  workingDir = rootDir
  outputs.upToDateWhen { false }
  outputs.cacheIf { false }
}

val topPage = layout.buildDirectory.dir("top-page")

val renderTopPage = tasks.register<JavaExec>("renderTopPage") {
  val main = kotlin.jvm().compilations.getByName("main")
  classpath(main.output.allOutputs, main.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.site.TopPageKt")
  javaLauncher.set(javaToolchains.launcherFor { useJbr() })
  // The Markdown files of MARKDOWN_PAGES, and the only folders their pictures may come from (PICTURE_FOLDERS in TopPage.kt), so that a changed one runs the task again.
  inputs.file(rootDir.resolve("README.md"))
  inputs.dir(rootDir.resolve("docs/lenses"))
  inputs.dir(rootDir.resolve("docs/images"))
  inputs.dir(rootDir.resolve("packaging"))
  outputs.dir(topPage)
  // A page whose file was removed or renamed would otherwise stay in the folder and be published with the rest.
  doFirst { delete(topPage) }
  val root = rootDir.absolutePath
  val into = topPage.map { it.asFile.absolutePath }
  argumentProviders.add(CommandLineArgumentProvider { listOf(root, into.get()) })
}

val catalogDistribution = tasks.named("wasmJsBrowserDistribution")
val catalogPages = layout.buildDirectory.dir("catalog-pages")

// GitHub Pages lets a browser keep every file for ten minutes under the same name, so after a deploy a new page could run an old catalog.js, whose wasm files are gone.
val versionCatalogPages = tasks.register<JavaExec>("versionCatalogPages") {
  val main = kotlin.jvm().compilations.getByName("main")
  classpath(main.output.allOutputs, main.runtimeDependencyFiles)
  mainClass.set("io.github.mataku.nikol.site.AssetVersions")
  javaLauncher.set(javaToolchains.launcherFor { useJbr() })
  inputs.files(catalogDistribution)
  outputs.dir(catalogPages)
  val from = catalogDistribution.map { it.outputs.files.singleFile.absolutePath }
  val into = catalogPages.map { it.asFile.absolutePath }
  argumentProviders.add(CommandLineArgumentProvider { listOf(from.get(), into.get()) })
}

// The site GitHub Pages serves: the README as the top page, the lens guides beside it, and the lens component catalog under lens/.
tasks.register<Sync>("assembleSite") {
  from(renderTopPage)
  from(catalogDistribution) {
    into("lens")
    exclude("*.html")
  }
  from(versionCatalogPages) { into("lens") }
  into(layout.buildDirectory.dir("site"))
}
