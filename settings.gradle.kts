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
include(":protocol")
include(":mod-core")
include(":os-bridge")
include(":mod")
include(":settings-core")
include(":ui-core")
include(":catalog")
include(":cli")
include(":lint")
include(":terminal-protocol")
include(":terminal-server")
