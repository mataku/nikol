package io.github.mataku.nikol.site

import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogIndexTest {
  private val examples = Path.of("site/src/wasmJsMain/resources/examples")
  private val entries = Regex("""\{ "id": "([^"]+)", "title": "([^"]+)",[^\n]*""").findAll(examples.resolve("index.json").readText()).toList()

  // Every part the guide documents is listed, so that a reader finds it even where the browser cannot run it.
  @Test
  fun everyDocumentedPartIsInTheCatalog() {
    val documented = Regex("""^\| `(ui\.[A-Za-z]+)\(""", RegexOption.MULTILINE).findAll(Path.of("docs/lenses/components.md").readText()).map { it.groupValues[1] }.toSet()
    val listed = entries.flatMap { Regex("""ui\.[A-Za-z]+""").findAll(it.groupValues[2]).map { name -> name.value }.toList() }.toSet()
    assertEquals(emptySet(), documented - listed, "parts the guide documents that the catalog does not list")
  }

  // That the others have a lens that draws is CatalogExamplesTest's, in the lens module, which runs them.
  @Test
  fun aPartThatDoesNotRunSaysWhy() {
    for (entry in entries.filter { "\"runs\": false" in it.value }) {
      assertTrue("\"why\": \"" in entry.value, "${entry.groupValues[2]} says why it does not run")
    }
  }
}
