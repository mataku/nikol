package io.github.mataku.nikol.test.support

import org.junit.AssumptionViolatedException

/**
 * Skips the running test on any system but macOS, with [reason]: what of macOS the test needs.
 * On macOS it does nothing, so that a missing file or program fails the test there rather than skipping it.
 */
@Suppress("PlatformApi") // The tests' own choice by OS, of which nothing reaches the app.
fun macOnly(reason: String) = macOnly(reason, System.getProperty("os.name").orEmpty())

internal fun macOnly(reason: String, os: String) {
  if (!os.startsWith("Mac")) throw AssumptionViolatedException("Runs on macOS only: $reason")
}
