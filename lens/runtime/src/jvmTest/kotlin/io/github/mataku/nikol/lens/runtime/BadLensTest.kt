package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits

class BadLensTest : BadLensContractTest() {
  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = QuickJsEngine(host, limits)
}
