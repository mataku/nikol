package io.github.mataku.nikol.cli

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class BytesTest {
  @Test
  fun chunksBeyondTheFirstBufferArriveWholeAndInOrder() {
    val bytes = Bytes()
    val chunk = ByteArray(5000) { (it % 251).toByte() }
    repeat(10) { bytes.add(chunk, chunk.size) }
    assertEquals(50_000, bytes.size)
    assertContentEquals(chunk, bytes.toByteArray().copyOfRange(45_000, 50_000))
  }

  @Test
  fun onlyTheCountOfAChunkIsTaken() {
    val bytes = Bytes()
    bytes.add("abcdef".encodeToByteArray(), 3)
    assertEquals("abc", bytes.toByteArray().decodeToString())
  }

  @Test
  fun findsAByteFromAPlace() {
    val bytes = Bytes()
    bytes.add("ab\ncd\n".encodeToByteArray(), 6)
    assertEquals(2, bytes.indexOf('\n'.code.toByte()))
    assertEquals(5, bytes.indexOf('\n'.code.toByte(), from = 3))
    assertEquals(-1, bytes.indexOf('z'.code.toByte()))
    assertEquals("ab", bytes.toByteArray(2).decodeToString())
  }
}
