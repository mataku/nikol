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
fun KotlinMultiplatformExtension.composeMain() {
  sourceSets.apply {
    val composeMain = create("composeMain") { dependsOn(getByName("commonMain")) }
    getByName("jvmMain").dependsOn(composeMain)
    getByName("wasmJsMain").dependsOn(composeMain)
  }
}
