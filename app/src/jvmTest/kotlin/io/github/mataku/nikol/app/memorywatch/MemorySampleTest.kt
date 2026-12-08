package io.github.mataku.nikol.app.memorywatch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MemorySampleTest {
  @Test
  fun readsTheFootprintInBytes() {
    val output = """
      |======================================================================
      |zsh [20239]: 64-bit    Footprint: 2064816 B (16384 bytes per page)
      |======================================================================
      |
      |Auxiliary data:
    """.trimMargin()

    assertEquals(2_064_816L, parseFootprint(output))
  }

  @Test
  fun aProcessThatCouldNotBeReadHasNoFootprint() {
    assertNull(parseFootprint("footprint: could not find process 99999"))
  }

  @Test
  fun theReportKeepsEveryCycleAndMissingValuesAsNull() {
    val samples = listOf(
      MemorySample(1, 100, 1000, 2000, listOf(300L, null), 40, 120),
      MemorySample(2, 110, null, 2100, emptyList(), 41, null),
    )

    assertEquals(
      """{"cycles":[""" +
        """{"cycle":1,"appHeap":100,"appFootprint":1000,"terminalServerFootprint":2000,"lensServerFootprints":[300,null],"appThreads":40,"appDescriptors":120},""" +
        """{"cycle":2,"appHeap":110,"appFootprint":null,"terminalServerFootprint":2100,"lensServerFootprints":[],"appThreads":41,"appDescriptors":null}""" +
        """],"error":null}""",
      memoryReport(samples, error = null).toString(),
    )
  }
}
