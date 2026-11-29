package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals

class ModScriptsTest {
  @Test
  fun everyHostFunctionTheBootstrapCallsIsListed() {
    val called = Regex("""host\(\s*"(\w+)"|nikol_host\.(\w+)""").findAll(MOD_BOOTSTRAP).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toSet()
    assertEquals(emptySet(), called - MOD_HOST_FUNCTIONS.toSet())
  }

  @Test
  fun importsResolveInsideTheModsFolderOnly() {
    assertEquals("lib/util.js", modModuleName("main.js", "./lib/util.js"))
    assertEquals("util.js", modModuleName("lib/a.js", "../util.js"))
    assertEquals(NIKOL_MODULE, modModuleName("main.js", "nikol"))
    assertEquals(true, isRefusedModule(modModuleName("main.js", "../outside.js")))
    assertEquals(true, isRefusedModule(modModuleName("main.js", "node:fs")))
  }
}
