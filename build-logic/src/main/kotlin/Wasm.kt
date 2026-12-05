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
