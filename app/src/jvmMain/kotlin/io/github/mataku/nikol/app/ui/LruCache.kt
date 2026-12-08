package io.github.mataku.nikol.app.ui

/** Keeps at most [capacity] entries and drops the one used longest ago, for caches whose keys come from untrusted output. */
internal class LruCache<K, V>(private val capacity: Int) {
  private val entries = object : LinkedHashMap<K, V>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > capacity
  }

  val size: Int get() = entries.size

  operator fun contains(key: K): Boolean = entries.containsKey(key)

  fun getOrPut(key: K, create: () -> V): V = entries[key] ?: create().also { entries[key] = it }

  private companion object {
    const val INITIAL_CAPACITY = 256
    const val LOAD_FACTOR = 0.75f
  }
}
