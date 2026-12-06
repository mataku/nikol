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
include(":lens-core")
include(":os-bridge")
include(":lens")
include(":settings-core")
include(":ui-core")
include(":site")
include(":cli")
include(":lint")
include(":terminal-protocol")
include(":terminal-server")
include(":lens-server-protocol")
include(":lens-server")
