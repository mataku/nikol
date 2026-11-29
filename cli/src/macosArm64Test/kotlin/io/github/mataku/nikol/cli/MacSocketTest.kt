package io.github.mataku.nikol.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MacSocketTest {
  @Test
  fun theSocketIsInApplicationSupport() {
    assertEquals("/Users/me/Library/Application Support/nikol/nikol.sock", socketPath("/Users/me"))
  }

  @Test
  fun aPathTheAddressCannotHoldIsRefused() {
    assertFailsWith<TransportException> { connectSocket("/" + "a".repeat(103)) }
  }

  @Test
  fun noSocketAtThePathIsAnError() {
    assertFailsWith<TransportException> { connectSocket("/tmp/nikol-no-such-socket") }
  }
}
