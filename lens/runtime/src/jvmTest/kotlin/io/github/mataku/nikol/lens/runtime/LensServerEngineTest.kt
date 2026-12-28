package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import org.junit.jupiter.api.AfterAll
import kotlin.test.AfterTest

class LensServerEngineTest : EngineContractTest() {
  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = pool.engine(host, limits)

  override fun LensEngine.memoryBytes(): Long = (this as LensServerEngine).memoryBytes()

  override fun LensEngine.awaitReleased(millis: Long): Boolean = (this as LensServerEngine).awaitReleased(millis)

  // After the lenses are closed, since a server can crash as it drops one.
  @AfterTest
  override fun closeEngines() {
    super.closeEngines()
    pool.assertNoCrash()
  }

  companion object {
    private val pool = SharedServerPool()

    @AfterAll
    @JvmStatic
    fun closeServers() = pool.close()
  }
}
