import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  id("nikol.multiplatform")
}

// detekt rules for nikol's own code, loaded by every module's detekt through the nikol.lint plugin in build-logic.
// The Gradle daemon keeps the rules it loaded, so run ./gradlew --stop after changing them.
kotlin {
  // The rules run inside detekt's worker, which may use an older JVM than the app's.
  jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
  sourceSets {
    jvmMain.dependencies {
      compileOnly(libs.detekt.api)
    }
    jvmTest.dependencies {
      implementation(libs.detekt.test)
    }
  }
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
