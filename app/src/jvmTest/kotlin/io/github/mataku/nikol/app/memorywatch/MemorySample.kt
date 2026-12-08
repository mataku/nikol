package io.github.mataku.nikol.app.memorywatch

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The memory of Nikol's processes at the end of one cycle; footprints are `phys_footprint` in bytes, null when it could not be read.
 * The app's threads and open descriptors are counted too, since a leaked thread or socket shows in neither the heap nor the footprint.
 */
data class MemorySample(
  val cycle: Int,
  val appHeap: Long,
  val appFootprint: Long?,
  val terminalServerFootprint: Long?,
  val lensServerFootprints: List<Long?>,
  val appThreads: Int,
  val appDescriptors: Long?,
)

private val FOOTPRINT = Regex("""\bFootprint: (\d+) B\b""")

/** The footprint in the output of `footprint -f bytes --noCategories -p <pid>`, which reports one process. */
fun parseFootprint(output: String): Long? = FOOTPRINT.find(output)?.groupValues?.get(1)?.toLongOrNull()

fun memoryReport(samples: List<MemorySample>, error: String?): JsonObject = buildJsonObject {
  put("cycles", buildJsonArray {
    samples.forEach { sample ->
      add(buildJsonObject {
        put("cycle", sample.cycle)
        put("appHeap", sample.appHeap)
        put("appFootprint", sample.appFootprint)
        put("terminalServerFootprint", sample.terminalServerFootprint)
        put("lensServerFootprints", buildJsonArray { sample.lensServerFootprints.forEach { add(JsonPrimitive(it)) } })
        put("appThreads", sample.appThreads)
        put("appDescriptors", sample.appDescriptors)
      })
    }
  })
  put("error", error)
}
