package io.github.mataku.nikol.lens

class BadLensTest : BadLensContractTest() {
  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = QuickJsEngine(host, limits)
}
