package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestReturnTypeTest {
  private val rule = TestReturnType(TestConfig("unitCalls" to listOf("runTest", "assertEquals")))

  private fun lines(code: String) = rule.lint(code.trimIndent(), compile = false).map { it.entity.location.source.line }

  @Test
  fun `reports a test that returns a value or may return one`() {
    val code = """
      class T {
        @Test fun number(): Int { return 1 }
        @Test fun blocking() = runBlocking { 1 }
        @Test fun qualified() = Layouts.verify()
        @Test fun literal() = 1
        @Test fun failure() = assertFailsWith<Error> { f() }
        @Ignore @kotlin.test.Test fun named() = f()
      }
    """
    assertEquals(listOf(2, 3, 4, 5, 6, 7), lines(code))
    assertTrue("write `: Unit`" in rule.lint(code.trimIndent(), compile = false).first().message)
  }

  @Test
  fun `reports a suspend test whatever type it declares`() {
    val code = "class T {\n@Test suspend fun block() { f() }\n@Test suspend fun declared(): Unit = f()\n}"
    assertEquals(listOf(2, 3), lines(code))
    assertTrue("drop `suspend`" in rule.lint(code, compile = false).first().message)
  }

  @Test
  fun `takes a test that returns nothing`() {
    val code = """
      class T {
        @Test fun block() { f() }
        @Test fun declared(): Unit = runBlocking { f() }
        @Test fun result(): TestResult = f()
        @Test fun coroutine() = runTest { f() }
        @Test fun assertion() = assertEquals(1, 1)
        fun helper() = runBlocking { 1 }
      }
    """
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `follows a function of the same file`() {
    val code = """
      class T {
        private fun show(actions: () -> Unit) = runTest { actions() }
        private fun check(value: Int) { f(value) }
        private fun read() = runBlocking { 1 }
        private fun assertEquals(a: Int) = a
        private fun loop() = loop()
        @Test fun shown() = show { f() }
        @Test fun checked() = check(1)
        @Test fun value() = read()
        @Test fun shadowed() = assertEquals(1)
        @Test fun endless() = loop()
      }
    """
    assertEquals(listOf(9, 10, 11), lines(code))
  }
}
