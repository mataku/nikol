package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModLintTest {
  private class FakeFiles : ModLintFiles {
    val texts = HashMap<String, String>()
    val folders = HashSet<String>()
    val outside = HashSet<String>()

    fun mod(name: String, manifest: String, vararg files: String) {
      folders += "/mods/$name"
      texts["/mods/$name/manifest.json"] = manifest
      files.forEach { texts["/mods/$name/$it"] = "x" }
    }

    override fun folders(folder: String): List<String>? =
      if (folder in folders || folders.any { it.startsWith("$folder/") }) folders.filter { it.substringBeforeLast('/') == folder }.map { it.substringAfterLast('/') } else null

    override fun info(path: String, root: String): FileInfo = when {
      path in outside -> FileInfo(FileState.OUTSIDE)
      path in texts -> FileInfo(FileState.REGULAR, texts.getValue(path).length.toLong())
      path in folders -> FileInfo(FileState.NOT_A_FILE)
      else -> FileInfo(FileState.MISSING)
    }

    override fun read(path: String, maxBytes: Long): String? = texts[path]?.takeIf { it.length <= maxBytes }
  }

  private val files = FakeFiles()

  private fun lint(folder: String = "/mods") = lintMods(folder, files)

  @Test
  fun aValidModHasNoProblems() {
    files.mod("inbox", """{"name":"Inbox","slot":"side","side":{"width":360,"background":true},"button":{"icon":"inbox.svg","label":"Inbox"}}""", "main.js", "inbox.svg")
    files.mod("containers", """{"slot":"popup","popup":{"width":860,"maxHeight":0.7},"button":{"icon":"play","tooltip":"Docker"}}""", "main.js")
    assertEquals(emptyList(), lint())
  }

  @Test
  fun oneModsFolderIsLintedAsOneMod() {
    files.mod("inbox", """{"slot":"popup"}""")
    assertEquals(listOf(LintProblem("main.js", "does not exist")), lintMods("/mods/inbox", files))
  }

  @Test
  fun aFolderThatIsNotThereGivesNull() {
    assertNull(lint("/nowhere"))
  }

  @Test
  fun reportsAFolderWithoutAManifest() {
    files.folders += "/mods/notes"
    assertEquals(listOf(LintProblem("notes/", "no manifest.json, so nikol skips this folder")), lint())
  }

  @Test
  fun reportsManifestsThatAreNotJsonObjects() {
    files.mod("a", "{", "main.js")
    files.mod("b", "[]", "main.js")
    val problems = lint()!!
    assertTrue(problems[0].path == "a/manifest.json" && problems[0].message.startsWith("not valid JSON"), problems.toString())
    assertEquals(LintProblem("b/manifest.json", "not a JSON object"), problems[1])
  }

  @Test
  fun reportsUnknownFieldsAtEveryLevel() {
    assertEquals(
      listOf("unknown field \"slots\"", "unknown field \"popup.height\"", "unknown field \"button.title\""),
      manifestProblems("""{"slots":"popup","slot":"popup","popup":{"height":3},"button":{"label":"A","title":"B"}}"""),
    )
  }

  @Test
  fun reportsValuesOfTheWrongType() {
    assertEquals(
      listOf("\"name\" must be a string", "\"slot\" must be a string", "\"main\" must be a string", "\"enabled\" must be true or false"),
      manifestProblems("""{"name":1,"slot":null,"main":[],"enabled":"false"}"""),
    )
  }

  @Test
  fun reportsAnUnknownSlotAndAMainOutsideTheFolder() {
    assertEquals(
      listOf("\"slot\" must be one of right, side, footer, sidebar, popup", "\"main\" must be a path inside the mod's folder"),
      manifestProblems("""{"slot":"left","main":"../shared/main.js"}"""),
    )
  }

  @Test
  fun reportsSizesThatNikolWouldClamp() {
    assertEquals(
      listOf("\"popup.width\" must be a whole number from 320 to 1200", "\"popup.maxHeight\" must be a number from 0.2 to 0.9"),
      manifestProblems("""{"slot":"popup","popup":{"width":5000,"maxHeight":"0.5"}}"""),
    )
    assertEquals(
      listOf("\"side.width\" must be a whole number from 280 to 640", "\"side.background\" must be true or false"),
      manifestProblems("""{"slot":"side","side":{"width":360.5,"background":1}}"""),
    )
  }

  @Test
  fun reportsSectionsTheSlotDoesNotRead() {
    assertEquals(
      listOf("\"popup\" is read only when \"slot\" is \"popup\" or \"side\"", "\"side\" is read only when \"slot\" is \"side\"", "\"button\" is read only when \"slot\" is \"popup\" or \"right\" or \"side\""),
      manifestProblems("""{"slot":"footer","popup":{},"side":{},"button":{"label":"A"}}"""),
    )
  }
  @Test
  fun aSidebarModMaySetALayoutNikolHas() {
    assertEquals(emptyList(), manifestProblems("""{"slot":"sidebar","sidebar":{"layout":"split"}}"""))
    assertEquals(
      listOf("unknown field \"sidebar.width\"", "\"sidebar.layout\" must be \"split\" or \"nested\""),
      manifestProblems("""{"slot":"sidebar","sidebar":{"width":200,"layout":"grid"}}"""),
    )
    assertEquals(listOf("\"sidebar\" is read only when \"slot\" is \"sidebar\""), manifestProblems("""{"sidebar":{"layout":"nested"}}"""))
  }

  @Test
  fun aSideModMayHaveAPopup() {
    assertEquals(emptyList(), manifestProblems("""{"slot":"side","popup":{"width":640},"side":{"width":560}}"""))
    assertEquals(listOf("\"popup.width\" must be a whole number from 320 to 1200"), manifestProblems("""{"slot":"side","popup":{"width":5000}}"""))
  }


  @Test
  fun reportsButtonsNikolWouldNotShowAsWritten() {
    assertEquals(
      listOf("\"button.icon\" must be one of play, stop, reload, branch, plus, or an SVG file in the mod's folder", "\"button.label\" is longer than 12 characters"),
      manifestProblems("""{"button":{"icon":"inbox","label":"Containers and images"}}"""),
    )
    assertEquals(listOf("\"button\" needs \"icon\" or \"label\""), manifestProblems("""{"button":{"label":" ","tooltip":"Docker"}}"""))
    assertEquals(listOf("\"button\" must be an object"), manifestProblems("""{"button":"play"}"""))
  }

  @Test
  fun reportsMissingFilesAnEnabledModNames() {
    files.mod("inbox", """{"slot":"side","main":"dist/main.js","button":{"icon":"inbox.svg"}}""")
    assertEquals(listOf(LintProblem("inbox/dist/main.js", "does not exist"), LintProblem("inbox/inbox.svg", "does not exist")), lint())
  }

  @Test
  fun aDisabledModNeedsNoFiles() {
    files.mod("footer", """{ "slot": "footer", "enabled": false }""")
    assertEquals(emptyList(), lint())
  }

  @Test
  fun reportsFilesThatLeaveTheModsFolderOrAreTooLarge() {
    files.mod("inbox", """{"slot":"side","button":{"icon":"inbox.svg"}}""", "main.js")
    files.outside += "/mods/inbox/main.js"
    files.texts["/mods/inbox/inbox.svg"] = "x".repeat(MAX_SVG_BYTES.toInt() + 1)
    assertEquals(
      listOf(LintProblem("inbox/main.js", "leads outside the mod's folder"), LintProblem("inbox/inbox.svg", "larger than 64 KiB, so nikol does not draw it")),
      lint(),
    )
  }

  @Test
  fun reportsAManifestLargerThan64KiB() {
    files.mod("inbox", "{}" + " ".repeat(64 * 1024), "main.js")
    assertEquals(listOf(LintProblem("inbox/manifest.json", "cannot be read or is larger than 64 KiB")), lint())
  }

  @Test
  fun reportsAManifestThatIsAFolder() {
    files.folders += "/mods/inbox"
    files.folders += "/mods/inbox/manifest.json"
    assertEquals(listOf(LintProblem("inbox/manifest.json", "not a regular file")), lint())
  }

  @Test
  fun reportsModsThatAreNeverLoadedBecauseAnotherComesFirst() {
    files.mod("b-panel", """{"slot":"right"}""", "main.js")
    files.mod("a-panel", "{}", "main.js")
    files.mod("c-panel", """{"slot":"right","enabled":false}""")
    files.mod("x-popup", """{"slot":"popup"}""", "main.js")
    files.mod("y-popup", """{"slot":"popup"}""", "main.js")
    assertEquals(
      listOf(LintProblem("b-panel/manifest.json", "never loaded: nikol loads only the first enabled mod with slot \"right\" in name order, which is a-panel")),
      lint(),
    )
  }

  @Test
  fun anEnabledModsMainIsLoadedWithItsImportsBesideIt() {
    files.mod("inbox", """{"main":"dist/main.js"}""")
    files.texts["/mods/inbox/dist/main.js"] = "main"
    files.texts["/mods/inbox/dist/lib/util.js"] = "util"
    val loaded = ArrayList<String>()
    val loader = ModLoader { source, imported ->
      loaded += source
      loaded += imported("lib/util.js").toString()
      loaded += imported("missing.js").toString()
      null
    }
    assertEquals(emptyList(), lintMods("/mods", files, loader))
    assertEquals(listOf("main", "util", "null"), loaded)
  }

  @Test
  fun aLoadProblemIsOneLine() {
    files.mod("inbox", "{}", "main.js")
    val problems = lintMods("/mods", files) { _, _ -> "SyntaxError: unexpected token\n    at main.js:3:5\n" }
    assertEquals(listOf(LintProblem("inbox/main.js", "SyntaxError: unexpected token at main.js:3:5")), problems)
  }

  @Test
  fun anImportThatLeadsOutsideIsNotRead() {
    files.mod("inbox", "{}", "main.js", "util.js")
    files.outside += "/mods/inbox/util.js"
    var read: String? = "unset"
    lintMods("/mods", files) { _, imported -> null.also { read = imported("util.js") } }
    assertNull(read)
  }

  @Test
  fun nothingIsLoadedForADisabledModOrAMissingMain() {
    files.mod("off", """{"enabled":false}""", "main.js")
    files.mod("none", "{}")
    var calls = 0
    lintMods("/mods", files) { _, _ -> null.also { calls++ } }
    assertEquals(0, calls)
  }

  @Test
  fun importsStopBeingReadOnceTheScriptsReachTheLimit() {
    files.mod("inbox", "{}", "main.js")
    val half = "x".repeat((MAX_SCRIPT_BYTES / 2).toInt())
    files.texts["/mods/inbox/a.js"] = half
    files.texts["/mods/inbox/b.js"] = half
    val read = ArrayList<Boolean>()
    lintMods("/mods", files) { _, imported -> null.also { read += imported("a.js") != null; read += imported("b.js") != null } }
    assertEquals(listOf(true, false), read)
  }
}
