import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlinMultiplatform)
}

// detekt rules for nikol's own code, loaded by the root project's detekt through detektPlugins.
// The Gradle daemon keeps the rules it loaded, so run ./gradlew --stop after changing them.
kotlin {
  jvmToolchain {
    languageVersion.set(JavaLanguageVersion.of(25))
    vendor.set(JvmVendorSpec.JETBRAINS)
  }
  // The rules run inside detekt's worker, which may use an older JVM than the app's.
  jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
  sourceSets {
    jvmMain.dependencies {
      compileOnly(libs.detekt.api)
    }
    jvmTest.dependencies {
      implementation(libs.detekt.test)
      implementation(libs.kotlin.test)
    }
  }
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
