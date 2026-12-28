package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.test.support.macOnly
import org.junit.AfterClass
import kotlin.test.AfterTest

/**
 * The bad lenses again, in a lens server. A crashed server also comes back as a failure, so each test also checks that no server crashed;
 * one the app killed because a call ran past its deadline, as a slow machine can make a heavy case do, is not a crash.
 */
class LensServerBadLensTest : BadLensContractTest() {
  init {
    macOnly(NEEDS_LENS_SERVER)
  }

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = pool.engine(host, limits)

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
