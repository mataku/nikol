import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinWasmJsTargetDsl

// Not run in a browser: the browser tests need Karma and Chrome, and commonTest already runs on the JVM and on Kotlin/Native.
@OptIn(ExperimentalWasmDsl::class)
fun KotlinMultiplatformExtension.browserWasm(configure: KotlinWasmJsTargetDsl.() -> Unit = {}) {
  wasmJs {
    browser {
      testTask { enabled = false }
    }
    // Off with the browser tests above: the Compose plugin fails `check` on a library without an executable, a setup only its browser
    // tests need. Adding binaries.executable() to ui-core and lens instead would bundle both with webpack for tests that never run.
    project.tasks.matching { it.name == "checkComposeUiTestConfigurationForWasmJs" }.configureEach { enabled = false }
    configure()
  }
}

/** Adds a `composeMain` source set that the JVM and the browser share, for Compose code that uses no JVM API. */
// Not dependsOn on the source sets: that turns off Kotlin's default hierarchy, which would then leave a nativeMain or appleMain folder out of the build without a word.
@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun KotlinMultiplatformExtension.composeMain() {
  applyDefaultHierarchyTemplate {
    common {
      group("compose") {
        withJvm()
        withWasmJs()
      }
    }
  }
}
