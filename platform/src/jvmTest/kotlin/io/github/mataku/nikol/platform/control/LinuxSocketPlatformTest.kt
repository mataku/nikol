package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LinuxSocketPlatformTest {
  @Test
  fun theAddressHoldsTheFamilyAndThePath() {
    val bytes = Arena.ofConfined().use { arena ->
      val address = arena.allocate(LinuxSocketPlatform.addressSize.toLong())
      LinuxSocketPlatform.writeAddress(address, "/tmp/s".toByteArray())
      address.toArray(JAVA_BYTE)
    }
    assertEquals(110, bytes.size)
    assertEquals(1, bytes[0].toInt())
    assertEquals(0, bytes[1].toInt())
    assertEquals("/tmp/s", String(bytes, 2, 6))
    assertEquals(0, bytes[8].toInt())
  }

  @Test
  fun aPathLongerThanTheAddressHoldsIsRefused() {
    Arena.ofConfined().use { arena ->
      val address = arena.allocate(LinuxSocketPlatform.addressSize.toLong())
      assertFailsWith<IllegalArgumentException> { LinuxSocketPlatform.writeAddress(address, ByteArray(108) { 'a'.code.toByte() }) }
    }
  }
}
