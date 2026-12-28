plugins {
  `kotlin-dsl`
}

dependencies {
  implementation(libs.compose.compiler.gradle.plugin)
  implementation(libs.detekt.gradle.plugin)
  implementation(libs.kotlin.gradle.plugin)
}
