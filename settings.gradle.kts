rootProject.name = "nikol"

pluginManagement {
  includeBuild("build-logic")
  repositories {
    exclusiveContent {
      forRepository { gradlePluginPortal() }
      filter { includeGroupAndSubgroups("org.gradle.toolchains") }
    }
    mavenCentral()
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
  repositories {
    exclusiveContent {
      forRepository { google() }
      filter { includeGroupAndSubgroups("androidx") }
    }
    mavenCentral()
  }
}

include(":app")
include(":agent-protocol")
include(":platform")
include(":settings-core")
include(":ui-core")
include(":site")
include(":test-support")
include(":cli")
include(":lint:code")
include(":lint:architecture")
include(":lens:core")
include(":lens:runtime")
include(":lens:protocol")
include(":lens:server")
include(":terminal:protocol")
include(":terminal:server")
