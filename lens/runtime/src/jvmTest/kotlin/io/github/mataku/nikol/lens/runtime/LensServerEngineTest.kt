package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.test.support.macOnly
import org.junit.AfterClass
import kotlin.test.AfterTest

class LensServerEngineTest : EngineContractTest() {
  init {
    macOnly(NEEDS_LENS_SERVER)
  }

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

    @AfterClass
    @JvmStatic
    fun closeServers() = pool.close()
  }
}
