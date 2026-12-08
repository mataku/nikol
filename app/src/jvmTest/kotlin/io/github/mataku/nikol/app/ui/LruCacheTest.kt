package io.github.mataku.nikol.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LruCacheTest {
  @Test
  fun keepsNoMoreThanItsCapacity() {
    val cache = LruCache<Int, Int>(3)
    for (key in 0 until 100) cache.getOrPut(key) { key }
    assertEquals(3, cache.size)
  }

  @Test
  fun dropsTheEntryUsedLongestAgo() {
    val cache = LruCache<Int, String>(2)
    cache.getOrPut(1) { "one" }
    cache.getOrPut(2) { "two" }
    cache.getOrPut(1) { error("cached") }
    cache.getOrPut(3) { "three" }
    assertTrue(1 in cache)
    assertFalse(2 in cache)
    assertTrue(3 in cache)
  }

  @Test
  fun createsAValueOnlyOnce() {
    val cache = LruCache<Int, Int>(2)
    var created = 0
    repeat(5) { cache.getOrPut(7) { ++created } }
    assertEquals(1, created)
  }
}
