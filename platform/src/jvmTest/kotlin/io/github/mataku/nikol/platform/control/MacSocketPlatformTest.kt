package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MacSocketPlatformTest {
  @Test
  fun theAddressHoldsItsLengthTheFamilyAndThePath() {
    val bytes = Arena.ofConfined().use { arena ->
      val address = arena.allocate(MacSocketPlatform.addressSize.toLong())
      MacSocketPlatform.writeAddress(address, "/tmp/s".toByteArray())
      address.toArray(JAVA_BYTE)
    }
    assertEquals(106, bytes[0].toInt())
    assertEquals(1, bytes[1].toInt())
    assertEquals("/tmp/s", String(bytes, 2, 6))
    assertEquals(0, bytes[8].toInt())
  }

  @Test
  fun aPathLongerThanTheAddressHoldsIsRefused() {
    Arena.ofConfined().use { arena ->
      val address = arena.allocate(MacSocketPlatform.addressSize.toLong())
      assertFailsWith<IllegalArgumentException> { MacSocketPlatform.writeAddress(address, ByteArray(104) { 'a'.code.toByte() }) }
    }
  }

  @Test
  fun theSocketIsInApplicationSupport() {
    assertEquals(Path.of("/Users/me/Library/Application Support/nikol/nikol.sock"), MacSocketPlatform.socketPath(Path.of("/Users/me")))
  }
}
