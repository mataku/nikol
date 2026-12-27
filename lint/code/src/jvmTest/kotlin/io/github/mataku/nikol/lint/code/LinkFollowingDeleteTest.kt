package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkFollowingDeleteTest {
  private val rule = LinkFollowingDelete(TestConfig())

  private fun lines(code: String) = rule.lint(code.trimIndent()).map { it.entity.location.source.line }

  @Test
  fun `reports the delete of a File however it is written`() {
    val code = """
      import java.io.File
      import java.nio.file.Path
      fun f(file: File, path: Path, maybe: File?) {
        file.deleteRecursively()
        path.toFile().deleteRecursively()
        maybe?.deleteRecursively()
        with(file) { deleteRecursively() }
        listOf(file).forEach(File::deleteRecursively)
      }
    """
    assertEquals(listOf(4, 5, 6, 7, 8), lines(code))
    assertTrue("import kotlin.io.path.deleteRecursively" in rule.lint(code.trimIndent()).first().message)
  }

  @Test
  fun `passes the delete of a Path`() {
    assertEquals(emptyList(), lines("import kotlin.io.path.deleteRecursively\nfun f(path: java.nio.file.Path) = path.deleteRecursively()"))
    assertEquals(emptyList(), lines("import kotlin.io.path.*\nfun f(file: java.io.File) = file.toPath().deleteRecursively()"))
  }

  @Test
  fun `reports what is written as a File in a file that also deletes a Path`() {
    val code = """
      import java.io.File
      import kotlin.io.path.deleteRecursively
      fun f(path: java.nio.file.Path) {
        path.deleteRecursively()
        path.toFile().deleteRecursively()
        File("build").deleteRecursively()
        path.toFile().canonicalFile.deleteRecursively()
        listOf(File("a")).forEach(File::deleteRecursively)
      }
    """
    assertEquals(listOf(5, 6, 7, 8), lines(code))
  }

  @Test
  fun `takes an import under another name for no import`() {
    assertEquals(listOf(2), lines("import kotlin.io.path.deleteRecursively as remove\nfun f(file: java.io.File) = file.deleteRecursively()"))
  }

  @Test
  fun `leaves other mentions of the name alone`() {
    assertEquals(emptyList(), lines("fun f(deleteRecursively: Boolean) = !deleteRecursively"))
  }
}
