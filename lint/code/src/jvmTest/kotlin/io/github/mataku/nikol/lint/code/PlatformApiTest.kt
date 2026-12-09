package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlatformApiTest {
  private val rule = PlatformApi(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "java.lang.ProcessBuilder", "reason" to "Run commands from the platform code."),
        mapOf("value" to "java.lang.Runtime.exec", "reason" to "Run commands from the platform code."),
        mapOf("value" to "java.awt.Desktop", "reason" to "Use ui/mac."),
        mapOf("value" to "java.lang.foreign.SymbolLookup", "reason" to "Load system libraries in the platform code."),
        mapOf("value" to "java.lang.foreign.Linker.nativeLinker", "reason" to "Use the linker in ffi/."),
      ),
    ),
  )

  private fun lines(code: String) = rule.lint(code.trimIndent()).map { it.entity.location.source.line }

  @Test
  fun `reports a java lang class, which needs no import, however it is written`() {
    val code = """
      fun f() {
        ProcessBuilder("ls").start()
        java.lang.ProcessBuilder("ls")
        val redirect = ProcessBuilder.Redirect.PIPE
      }
    """
    assertEquals(listOf(2, 3, 4), lines(code))
    assertTrue("Run commands from the platform code." in rule.lint("fun f() = ProcessBuilder(\"ls\")").single().message)
  }

  @Test
  fun `reports the forbidden member of a java lang class and leaves its other members alone`() {
    assertEquals(listOf(1), lines("fun f(c: String) = Runtime.getRuntime().exec(c)"))
    assertEquals(listOf(1), lines("fun f(c: String) = java.lang.Runtime.getRuntime().exec(arrayOf(c))"))
    assertEquals(listOf(1), lines("fun f(c: String) = Runtime.getRuntime().run { exec(c) }"))
    assertEquals(listOf(1), lines("val run = Runtime.getRuntime()::exec"))
    assertEquals(listOf(2), lines("import java.lang.Runtime.getRuntime\nfun f(c: String) = getRuntime().exec(c)"))
    assertEquals(listOf(2), lines("import java.lang.Runtime.getRuntime as runtime\nfun f(c: String) = runtime().exec(c)"))
    assertEquals(listOf(2), lines("import java.lang.foreign.Linker\nval linker = Linker.nativeLinker()"))
    assertEquals(listOf(1), lines("val linker = java.lang.foreign.Linker.nativeLinker()"))
    assertEquals(emptyList(), lines("fun f() = Runtime.getRuntime().availableProcessors()"))
    assertEquals(emptyList(), lines("fun f(lens: Lens) = lens.exec(\"ls\")"))
  }

  @Test
  fun `leaves a class of the same name from elsewhere alone`() {
    assertEquals(emptyList(), lines("import my.own.ProcessBuilder\nfun f() = ProcessBuilder()"))
    assertEquals(emptyList(), lines("fun f(x: Other) = x.ProcessBuilder"))
    assertEquals(emptyList(), lines("class ProcessBuilder\nfun f() = ProcessBuilder()"))
  }

  // The price of telling a member without its type: in a file that names the class, a function of the code's own by that name is reported too.
  @Test
  fun `takes every call of the member's name for the member in a file that names its class`() {
    assertEquals(listOf(2), lines("val cores = Runtime.getRuntime().availableProcessors()\nfun f(host: Host) = host.exec(\"ls\")"))
  }

  @Test
  fun `reports a forbidden class where it is named, imported or in full`() {
    assertEquals(listOf(1, 1), lines("fun f() = java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)"))
    assertEquals(listOf(2), lines("import java.awt.Desktop\nfun f() = Desktop.getDesktop().open(java.io.File(\"/\"))"))
    assertEquals(listOf(2), lines("import java.awt.Desktop.Action\nval open = Action.OPEN"))
    assertEquals(listOf(2), lines("import java.lang.foreign.SymbolLookup\nval lookup = SymbolLookup.loaderLookup()"))
  }

  @Test
  fun `reports the name of the OS property wherever it is a whole string, and leaves other properties alone`() {
    val code = """
      const val KEY = "os.name"
      fun f() {
        System.getProperty("os.name")
        System.getProperty("user.home")
        java.lang.System.getProperty("os.name", "")
        // System.getProperty("os.name")
        println("call System.getProperty(\"os.name\")")
        System.getProperties()["os.name"]
        System.getProperty(KEY)
      }
    """
    assertEquals(listOf(1, 3, 5, 8), lines(code))
    val quotes = "\"\"\""
    assertEquals(listOf(1), lines("val os = System.getProperty(${quotes}os.name$quotes)"))
  }

  @Test
  fun `leaves a suppressed use alone`() {
    val code = """
      @Suppress("PlatformApi")
      fun allowed() = System.getProperty("os.name")
      fun other() = System.getProperty("os.name")
    """
    assertEquals(listOf(3), lines(code))
  }
}
