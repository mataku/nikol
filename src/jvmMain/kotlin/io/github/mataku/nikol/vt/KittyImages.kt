package io.github.mataku.nikol.vt

import io.github.mataku.nikol.ffi.checkOk
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

/** Reads the images of a render state and their pixels; not thread-safe, so the engine calls it under its frame lock. */
internal class KittyImages(arena: Arena) {
  private val iterator: MemorySegment
  private val iteratorRef = arena.allocate(ADDRESS)
  private val keys = arena.allocate(JAVA_INT, PLACEMENT_KEYS.size.toLong())
  private val values = arena.allocate(ADDRESS, PLACEMENT_KEYS.size.toLong())
  private val slots = arena.allocate(SLOT * PLACEMENT_KEYS.size, 8)
  private val written = arena.allocate(JAVA_LONG)
  private val out = arena.allocate(16, 8)
  private var listGeneration = 0L
  private var placements = emptyList<ImagePlacement>()
  private val sent = HashMap<Int, Long>()

  init {
    checkOk(Vt.imageIteratorNew.invoke(MemorySegment.NULL, out) as Int, "image_iterator_new")
    iterator = out.get(ADDRESS, 0)
    iteratorRef.set(ADDRESS, 0, iterator)
    PLACEMENT_KEYS.forEachIndexed { index, key ->
      keys.setAtIndex(JAVA_INT, index.toLong(), key)
      values.setAtIndex(ADDRESS, index.toLong(), slots.asSlice(SLOT * index, SLOT))
    }
  }

  fun placements(state: MemorySegment): List<ImagePlacement> {
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_IMAGE_PLACEMENTS_GENERATION, out) as Int, "image_placements_generation")
    val generation = out.get(JAVA_LONG, 0)
    if (generation == 0L) {
      listGeneration = 0
      placements = emptyList()
      return placements
    }
    if (generation == listGeneration) return placements
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_IMAGE_ITERATOR, iteratorRef) as Int, "image_iterator")
    val found = ArrayList<ImagePlacement>()
    while (Vt.imageIteratorNext.invoke(iterator) as Boolean) {
      slots.fill(0)
      if (Vt.imageGetMulti.invoke(iterator, PLACEMENT_KEYS.size.toLong(), keys, values, written) as Int != Vt.RESULT_SUCCESS) continue
      if (int(0) != Vt.IMAGE_PROTOCOL_KITTY) continue
      found += ImagePlacement(
        image = int(1),
        generation = slots.get(JAVA_LONG, SLOT * 2),
        layer = ImageLayer.entries.getOrNull(int(3)) ?: continue,
        z = int(4),
        col = int(5),
        row = int(6),
        offsetX = int(7),
        offsetY = int(8),
        width = int(9),
        height = int(10),
        sourceX = int(11),
        sourceY = int(12),
        sourceWidth = int(13),
        sourceHeight = int(14),
      )
    }
    listGeneration = generation
    placements = found.sortedWith(compareBy({ it.layer }, { it.z }))
    return placements
  }

  /**
   * The pixels of placed images whose generation the reader has not been sent, or of all of them when [all].
   * Call it under the terminal's lock: the pixels are valid only until the terminal is next written to.
   * More output may have come since the render state was taken, so an image is read at its own generation, and one that is gone is skipped.
   */
  fun pixels(terminal: MemorySegment, placed: List<ImagePlacement>, all: Boolean): List<CopiedPixels> {
    if (all) sent.clear()
    val ids = placed.mapTo(HashSet()) { it.image }
    sent.keys.retainAll(ids)
    if (ids.isEmpty()) return emptyList()
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_KITTY_GRAPHICS, out) as Int, "kitty_graphics")
    val graphics = out.get(ADDRESS, 0)
    return ids.mapNotNull { id ->
      val image = Vt.kittyImage.invoke(graphics, id) as MemorySegment
      if (image == MemorySegment.NULL) return@mapNotNull null
      val generation = imageLong(image, Vt.KITTY_IMAGE_GENERATION) ?: return@mapNotNull null
      if (sent[id] == generation) return@mapNotNull null
      val width = imageInt(image, Vt.KITTY_IMAGE_WIDTH) ?: return@mapNotNull null
      val height = imageInt(image, Vt.KITTY_IMAGE_HEIGHT) ?: return@mapNotNull null
      val format = imageInt(image, Vt.KITTY_IMAGE_FORMAT) ?: return@mapNotNull null
      if (Vt.kittyImageGet.invoke(image, Vt.KITTY_IMAGE_PIXELS, out) as Int != Vt.RESULT_SUCCESS) return@mapNotNull null
      val data = out.get(ADDRESS, 0).reinterpret(out.get(JAVA_LONG, 8))
      val copied = copyOf(id, generation, data, width, height, format) ?: return@mapNotNull null
      sent[id] = generation
      copied
    }
  }

  fun close() {
    Vt.imageIteratorFree.invoke(iterator)
  }

  private fun int(index: Int): Int = slots.get(JAVA_INT, SLOT * index)

  private fun imageInt(image: MemorySegment, key: Int): Int? =
    if (Vt.kittyImageGet.invoke(image, key, out) as Int == Vt.RESULT_SUCCESS) out.get(JAVA_INT, 0) else null

  private fun imageLong(image: MemorySegment, key: Int): Long? =
    if (Vt.kittyImageGet.invoke(image, key, out) as Int == Vt.RESULT_SUCCESS) out.get(JAVA_LONG, 0) else null

  internal companion object {
    const val SLOT = 8L

    // In the order the placement fields are read above; each value gets an 8-byte slot, wide enough for the u64 generation.
    val PLACEMENT_KEYS = intArrayOf(1, 2, 3, 4, 5, 6, 7, 10, 11, 12, 13, 14, 15, 16, 17)

    fun copyOf(image: Int, generation: Long, data: MemorySegment, width: Int, height: Int, format: Int): CopiedPixels? {
      val count = width.toLong() * height
      val channels = when (format) {
        Vt.KITTY_FORMAT_RGBA -> 4
        Vt.KITTY_FORMAT_RGB -> 3
        Vt.KITTY_FORMAT_GRAY_ALPHA -> 2
        Vt.KITTY_FORMAT_GRAY -> 1
        else -> return null
      }
      if (data.byteSize() < count * channels || count * 4 > Int.MAX_VALUE) return null
      return CopiedPixels(image, generation, width, height, channels, data.asSlice(0, count * channels).toArray(JAVA_BYTE))
    }

    fun rgbaOf(source: ByteArray, channels: Int, count: Int): ByteArray {
      if (channels == 4) return source
      val rgba = ByteArray(count * 4)
      for (pixel in 0 until count) {
        val from = pixel * channels
        val to = pixel * 4
        when (channels) {
          3 -> {
            rgba[to] = source[from]
            rgba[to + 1] = source[from + 1]
            rgba[to + 2] = source[from + 2]
            rgba[to + 3] = -1
          }
          2 -> {
            rgba[to] = source[from]
            rgba[to + 1] = source[from]
            rgba[to + 2] = source[from]
            rgba[to + 3] = source[from + 1]
          }
          else -> {
            rgba[to] = source[from]
            rgba[to + 1] = source[from]
            rgba[to + 2] = source[from]
            rgba[to + 3] = -1
          }
        }
      }
      return rgba
    }
  }
}

/** An image's pixels copied out of the terminal as they were sent, to be widened to RGBA once the terminal's lock is released. */
class CopiedPixels(val image: Int, val generation: Long, val width: Int, val height: Int, private val channels: Int, private val source: ByteArray) {
  fun toPixels(): ImagePixels = ImagePixels(image, generation, width, height, KittyImages.rgbaOf(source, channels, width * height))
}
