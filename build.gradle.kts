import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainSpec
import org.gradle.jvm.toolchain.JvmVendorSpec
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  alias(libs.plugins.kotlinMultiplatform)
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
  alias(libs.plugins.kotlinSerialization)
}

fun JavaToolchainSpec.useJbr() {
  languageVersion.set(JavaLanguageVersion.of(25))
  vendor.set(JvmVendorSpec.JETBRAINS)
}

kotlin {
  jvmToolchain { useJbr() }
  jvm()
  // Only compiles commonMain: with a JVM target alone, JVM APIs used in commonMain would still build.
  macosArm64()
  sourceSets {
    commonMain.dependencies {
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.kotlinx.serialization.json)
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
    jvmMain.dependencies {
      implementation(libs.compose.runtime)
      implementation(libs.compose.foundation)
      implementation(libs.compose.ui)
      implementation(compose.desktop.currentOs)
      implementation(libs.kotlinx.coroutines.swing)
      implementation(libs.jbr.api)
    }
    jvmTest.dependencies {
      implementation(libs.compose.ui.test)
    }
  }
}

// Adding the Compose runtime to commonMain instead would let Compose state leak into code that must stay toolkit free.
composeCompiler {
  targetKotlinPlatforms.set(setOf(KotlinPlatformType.jvm))
}

val nativeArgs = listOf(
  "--enable-native-access=ALL-UNNAMED",
  "-Dnikol.native=${layout.projectDirectory.dir("native").asFile.absolutePath}",
)

tasks.withType<Test>().configureEach {
  jvmArgs(nativeArgs)
  testLogging { events("failed") }
  providers.gradleProperty("shots").orNull?.let { systemProperty("nikol.shots", it) }
}

compose.desktop {
  application {
    mainClass = "io.github.mataku.nikol.MainKt"
    javaHome = javaToolchains.launcherFor { useJbr() }.get().metadata.installationPath.asFile.absolutePath
    jvmArgs(*nativeArgs.toTypedArray(), "-Xdock:name=nikol")
  }
}
