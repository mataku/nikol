package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import kotlin.test.AfterTest
import kotlin.test.assertEquals

class LensServerEngineTest : EngineContractTest() {
  private val pool = TestServerPool()

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = pool.engine(host, limits)

  override fun LensEngine.memoryBytes(): Long = (this as LensServerEngine).memoryBytes()

  override fun LensEngine.awaitReleased(millis: Long): Boolean = (this as LensServerEngine).awaitReleased(millis)

  @AfterTest
  fun noServerCrashed() {
    assertEquals(emptyList(), pool.crashes(), "lens servers that crashed, by exit value")
    pool.close()
  }
}
