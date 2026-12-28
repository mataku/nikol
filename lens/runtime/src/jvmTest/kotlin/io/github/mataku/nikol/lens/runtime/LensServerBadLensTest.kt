package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import org.junit.jupiter.api.AfterAll
import kotlin.test.AfterTest

/**
 * The bad lenses again, in a lens server. A crashed server also comes back as a failure, so each test also checks that no server crashed;
 * one the app killed because a call ran past its deadline, as a slow machine can make a heavy case do, is not a crash.
 */
class LensServerBadLensTest : BadLensContractTest() {
  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = pool.engine(host, limits)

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
