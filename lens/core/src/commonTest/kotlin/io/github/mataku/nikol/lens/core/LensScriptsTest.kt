package io.github.mataku.nikol.lens.core

import kotlin.test.Test
import kotlin.test.assertEquals

class LensScriptsTest {
  @Test
  fun everyHostFunctionTheBootstrapCallsIsListed() {
    val called = Regex("""host\(\s*"(\w+)"|nikol_host\.(\w+)""").findAll(LENS_BOOTSTRAP).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toSet()
    assertEquals(emptySet(), called - LENS_HOST_FUNCTIONS.toSet())
  }

  @Test
  fun importsResolveInsideTheLensFolderOnly() {
    assertEquals("lib/util.js", lensModuleName("main.js", "./lib/util.js"))
    assertEquals("util.js", lensModuleName("lib/a.js", "../util.js"))
    assertEquals(NIKOL_MODULE, lensModuleName("main.js", "nikol"))
    assertEquals(true, isRefusedModule(lensModuleName("main.js", "../outside.js")))
    assertEquals(true, isRefusedModule(lensModuleName("main.js", "node:fs")))
  }
}
