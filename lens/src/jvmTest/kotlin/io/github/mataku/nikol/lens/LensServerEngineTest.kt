package io.github.mataku.nikol.lens

import kotlin.test.AfterTest
import kotlin.test.assertFalse

class LensServerEngineTest : EngineContractTest() {
  private val client = TestLensServers.start()

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = LensServerEngine(client, host, limits)

  override fun LensEngine.memoryBytes(): Long = (this as LensServerEngine).memoryBytes()

  override fun LensEngine.awaitReleased(millis: Long): Boolean = (this as LensServerEngine).awaitReleased(millis)

  @AfterTest
  fun theServerStillRuns() {
    assertFalse(client.isEnded, "the lens server ended")
    client.close()
  }
}
