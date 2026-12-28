package io.github.mataku.nikol.test.support

import org.junit.AssumptionViolatedException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class MacOnlyTest {
  @Test
  fun macRunsTheTest() {
    macOnly("AppKit", os = "Mac OS X")
  }

  @Test
  fun anotherSystemSkipsItWithTheReason() {
    val skipped = assertFailsWith<AssumptionViolatedException> { macOnly("AppKit", os = "Linux") }
    assertContains(skipped.message.orEmpty(), "AppKit")
  }
}
