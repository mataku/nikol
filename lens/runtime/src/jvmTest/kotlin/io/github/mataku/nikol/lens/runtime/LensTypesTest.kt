package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LENS_BOOTSTRAP
import io.github.mataku.nikol.lens.core.NIKOL_EXPORTS
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** examples/lenses/nikol.d.ts is written by hand, so a name added to the API and not to it would go unnoticed; what each name takes is checked by type-checking the example lenses (scripts/lens-check). */
class LensTypesTest {
  private val types = File("examples/lenses/nikol.d.ts").readText()

  @Test
  fun everyExportOfTheModuleHasAType() {
    val exported = Regex("""export const \{([^}]*)\}""").find(NIKOL_EXPORTS)!!.groupValues[1].split(",").map { it.trim() }
    assertTrue(exported.size > 10, "$exported")
    assertEquals(emptyList(), exported.filterNot { "export const $it: Nikol.Api[\"$it\"];" in types })
    val api = types.substringAfter("interface Api {").substringBefore("\n  }\n")
    assertEquals(emptyList(), exported.filterNot { Regex("""\n    $it[:(<]""").containsMatchIn(api) })
  }

  @Test
  fun everyPartHasAType() {
    val parts = Regex("""\n      (\w+): \(""").findAll(LENS_BOOTSTRAP.substringAfter("const ui = {").substringBefore("\n    };")).map { it.groupValues[1] }.toList()
    assertTrue(parts.size > 30, "$parts")
    val ui = types.substringAfter("interface Ui {").substringBefore("\n  }\n")
    assertEquals(emptyList(), parts.filterNot { "\n    $it(" in ui })
  }

  @Test
  fun everyFunctionOfAPartHasAType() {
    val options = Regex("""(\w+): "(on[A-Z]\w+)"""").findAll(LENS_BOOTSTRAP.substringAfter("const OPTION_OF = {").substringBefore("}")).map { it.groupValues[2] }.toList()
    assertEquals(6, options.size, "$options")
    assertEquals(emptyList(), options.filterNot { "$it?: On<" in types })
  }
}
