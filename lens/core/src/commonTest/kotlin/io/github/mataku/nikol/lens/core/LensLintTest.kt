package io.github.mataku.nikol.lens.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val GIT_LOG = """{"permissions":{"exec":{"log":{"program":"git","args":["log"]}}}}"""

class LensLintTest {
  private class FakeFiles : LensLintFiles {
    val texts = HashMap<String, String>()
    val folders = HashSet<String>()
    val outside = HashSet<String>()

    fun lens(name: String, manifest: String, vararg files: String) {
      folders += "/lenses/$name"
      texts["/lenses/$name/manifest.json"] = manifest
      files.forEach { texts["/lenses/$name/$it"] = "x" }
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

  private fun lint(folder: String = "/lenses") = lintLenses(folder, files)

  @Test
  fun aValidLensHasNoProblems() {
    files.lens("inbox", """{"name":"Inbox","slot":"side","side":{"width":360,"background":true},"button":{"icon":"inbox.svg","label":"Inbox"}}""", "main.js", "inbox.svg")
    files.lens("containers", """{"slot":"popup","popup":{"width":860,"maxHeight":0.7},"button":{"icon":"play","tooltip":"Docker"}}""", "main.js")
    assertEquals(emptyList(), lint())
  }

  @Test
  fun oneLensFolderIsLintedAsOneLens() {
    files.lens("inbox", """{"slot":"popup"}""")
    assertEquals(listOf(LintProblem("main.js", "does not exist")), lintLenses("/lenses/inbox", files))
  }

  @Test
  fun aFolderThatIsNotThereGivesNull() {
    assertNull(lint("/nowhere"))
  }

  @Test
  fun reportsAFolderWithoutAManifest() {
    files.folders += "/lenses/notes"
    assertEquals(listOf(LintProblem("notes/", "no manifest.json, so Nikol skips this folder")), lint())
  }

  @Test
  fun reportsManifestsThatAreNotJsonObjects() {
    files.lens("a", "{", "main.js")
    files.lens("b", "[]", "main.js")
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
      listOf("\"slot\" must be one of right, side, footer, sidebar, popup, header", "\"main\" must be a path inside the lens's folder"),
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
    assertEquals(listOf("\"side.closeButton\" must be true or false"), manifestProblems("""{"slot":"side","side":{"closeButton":"false"}}"""))
  }

  @Test
  fun warnsOfACloseButtonHiddenWithoutATabBarButton() {
    files.lens("notes", """{"slot":"side","side":{"closeButton":false}}""", "main.js")
    files.lens("inbox", """{"slot":"side","side":{"closeButton":false},"button":{"label":"Inbox"}}""", "main.js")
    assertEquals(
      listOf(LintProblem("notes/manifest.json", "\"side.closeButton\" is false but the lens has no \"button\", so Nikol shows the × anyway: it is then the only way to close the side", warning = true)),
      lint(),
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
  fun aSidebarLensMaySetALayoutNikolHas() {
    assertEquals(emptyList(), manifestProblems("""{"slot":"sidebar","sidebar":{"layout":"split"}}"""))
    assertEquals(
      listOf("unknown field \"sidebar.width\"", "\"sidebar.layout\" must be \"split\" or \"nested\""),
      manifestProblems("""{"slot":"sidebar","sidebar":{"width":200,"layout":"grid"}}"""),
    )
    assertEquals(listOf("\"sidebar\" is read only when \"slot\" is \"sidebar\""), manifestProblems("""{"sidebar":{"layout":"nested"}}"""))
  }

  @Test
  fun aSideLensMayHaveAPopup() {
    assertEquals(emptyList(), manifestProblems("""{"slot":"side","popup":{"width":640},"side":{"width":560}}"""))
    assertEquals(listOf("\"popup.width\" must be a whole number from 320 to 1200"), manifestProblems("""{"slot":"side","popup":{"width":5000}}"""))
  }


  @Test
  fun reportsButtonsNikolWouldNotShowAsWritten() {
    assertEquals(
      listOf("\"button.icon\" must be one of play, stop, reload, branch, plus, sort, or an SVG file in the lens's folder", "\"button.label\" is longer than 12 characters"),
      manifestProblems("""{"button":{"icon":"inbox","label":"Containers and images"}}"""),
    )
    assertEquals(listOf("\"button\" needs \"icon\" or \"label\""), manifestProblems("""{"button":{"label":" ","tooltip":"Docker"}}"""))
    assertEquals(listOf("\"button\" must be an object"), manifestProblems("""{"button":"play"}"""))
  }

  @Test
  fun reportsMissingFilesAnEnabledLensNames() {
    files.lens("inbox", """{"slot":"side","main":"dist/main.js","button":{"icon":"inbox.svg"}}""")
    assertEquals(listOf(LintProblem("inbox/dist/main.js", "does not exist"), LintProblem("inbox/inbox.svg", "does not exist")), lint())
  }

  @Test
  fun aDisabledLensNeedsNoFiles() {
    files.lens("footer", """{ "slot": "footer", "enabled": false }""")
    assertEquals(emptyList(), lint())
  }

  @Test
  fun reportsFilesThatLeaveTheLensFolderOrAreTooLarge() {
    files.lens("inbox", """{"slot":"side","button":{"icon":"inbox.svg"}}""", "main.js")
    files.outside += "/lenses/inbox/main.js"
    files.texts["/lenses/inbox/inbox.svg"] = "x".repeat(MAX_SVG_BYTES.toInt() + 1)
    assertEquals(
      listOf(LintProblem("inbox/main.js", "leads outside the lens's folder"), LintProblem("inbox/inbox.svg", "larger than 64 KiB, so Nikol does not draw it")),
      lint(),
    )
  }

  @Test
  fun reportsAManifestLargerThan64KiB() {
    files.lens("inbox", "{}" + " ".repeat(64 * 1024), "main.js")
    assertEquals(listOf(LintProblem("inbox/manifest.json", "cannot be read or is larger than 64 KiB")), lint())
  }

  @Test
  fun reportsAManifestThatIsAFolder() {
    files.folders += "/lenses/inbox"
    files.folders += "/lenses/inbox/manifest.json"
    assertEquals(listOf(LintProblem("inbox/manifest.json", "not a regular file")), lint())
  }

  @Test
  fun reportsLensesThatAreNeverLoadedBecauseAnotherComesFirst() {
    files.lens("b-panel", """{"slot":"right"}""", "main.js")
    files.lens("a-panel", "{}", "main.js")
    files.lens("c-panel", """{"slot":"right","enabled":false}""")
    files.lens("x-popup", """{"slot":"popup"}""", "main.js")
    files.lens("y-popup", """{"slot":"popup"}""", "main.js")
    assertEquals(
      listOf(LintProblem("b-panel/manifest.json", "never loaded: Nikol loads only the first enabled lens with slot \"right\" in name order, which is a-panel")),
      lint(),
    )
  }

  @Test
  fun anEnabledLensMainIsLoadedWithItsImportsBesideIt() {
    files.lens("inbox", """{"main":"dist/main.js"}""")
    files.texts["/lenses/inbox/dist/main.js"] = "main"
    files.texts["/lenses/inbox/dist/lib/util.js"] = "util"
    val loaded = ArrayList<String>()
    val loader = LensLoader { source, imported ->
      loaded += source
      loaded += imported("lib/util.js").toString()
      loaded += imported("missing.js").toString()
      null
    }
    assertEquals(emptyList(), lintLenses("/lenses", files, loader))
    assertEquals(listOf("main", "util", "null"), loaded)
  }

  @Test
  fun aLoadProblemIsOneLine() {
    files.lens("inbox", "{}", "main.js")
    val problems = lintLenses("/lenses", files) { _, _ -> "SyntaxError: unexpected token\n    at main.js:3:5\n" }
    assertEquals(listOf(LintProblem("inbox/main.js", "SyntaxError: unexpected token at main.js:3:5")), problems)
  }

  @Test
  fun anImportThatLeadsOutsideIsNotRead() {
    files.lens("inbox", "{}", "main.js", "util.js")
    files.outside += "/lenses/inbox/util.js"
    var read: String? = "unset"
    lintLenses("/lenses", files) { _, imported -> null.also { read = imported("util.js") } }
    assertNull(read)
  }

  @Test
  fun nothingIsLoadedForADisabledLensOrAMissingMain() {
    files.lens("off", """{"enabled":false}""", "main.js")
    files.lens("none", "{}")
    var calls = 0
    lintLenses("/lenses", files) { _, _ -> null.also { calls++ } }
    assertEquals(0, calls)
  }

  @Test
  fun importsStopBeingReadOnceTheScriptsReachTheLimit() {
    files.lens("inbox", "{}", "main.js")
    val half = "x".repeat((MAX_SCRIPT_BYTES / 2).toInt())
    files.texts["/lenses/inbox/a.js"] = half
    files.texts["/lenses/inbox/b.js"] = half
    val read = ArrayList<Boolean>()
    lintLenses("/lenses", files) { _, imported -> null.also { read += imported("a.js") != null; read += imported("b.js") != null } }
    assertEquals(listOf(true, false), read)
  }

  @Test
  fun reportsPermissionsOfTheWrongShape() {
    assertEquals(listOf("\"permissions\" must be an object"), manifestProblems("""{"permissions":["git"]}"""))
    assertEquals(
      listOf(
        "unknown field \"permissions.network\"",
        "\"permissions.exec\" must name commands, such as {\"status\": {\"program\": \"git\", \"args\": [\"status\"]}}",
        "\"permissions.webview\" must be true or false",
      ),
      manifestProblems("""{"permissions":{"network":true,"exec":"git","webview":"yes"}}"""),
    )
    assertEquals(
      listOf("\"permissions.exec\" must name commands, such as {\"status\": {\"program\": \"git\", \"args\": [\"status\"]}}"),
      manifestProblems("""{"permissions":{"exec":["git"]}}"""),
    )
    assertEquals(emptyList(), manifestProblems("""{"permissions":{"exec":{"status":{"program":"git","args":["status"]}},"webview":true}}"""))
  }

  @Test
  fun reportsAFolderThatIsNeitherAPathNorOneParameter() {
    fun problems(command: String) = manifestProblems("""{"permissions":{"exec":{"x":$command}}}""")
    assertEquals(emptyList(), problems("""{"program":"git","args":["status"],"directory":"{dir}"}"""))
    assertEquals(emptyList(), problems("""{"program":"git","args":"*","directory":"~/src"}"""))
    val shape = "\"permissions.exec.x.directory\" must be an absolute path, a path from the home folder such as \"~/src\", or one parameter such as \"{folder}\""
    assertEquals(listOf(shape), problems("""{"program":"ls","directory":"src"}"""))
    assertEquals(listOf(shape), problems("""{"program":"ls","directory":"{dirs...}"}"""))
    assertEquals(listOf(shape), problems("""{"program":"ls","directory":["/tmp"]}"""))
    assertEquals(
      listOf("\"permissions.exec.x.directory\" must be a path, since a command with \"args\": \"*\" takes no parameters"),
      problems("""{"program":"git","args":"*","directory":"{dir}"}"""),
    )
    assertEquals(
      listOf("\"permissions.exec.x.directory\" uses a parameter that \"permissions.exec.x.args\" takes as a list, so Nikol leaves the command out"),
      problems("""{"program":"ls","args":["{dir...}"],"directory":"{dir}"}"""),
    )
    assertEquals(
      listOf("\"permissions.exec.x.args\" uses a parameter both as {name} and as {name...}, so Nikol leaves the command out"),
      problems("""{"program":"ls","args":["{a}","{a...}"],"directory":"/tmp"}"""),
    )
    assertEquals(listOf("\"permissions.directory\" must be true or false"), manifestProblems("""{"permissions":{"directory":"yes"}}"""))
    assertEquals(emptyList(), manifestProblems("""{"permissions":{"directory":true}}"""))
  }

  @Test
  fun reportsAParameterUsedAsOneValueAndAsAList() {
    assertEquals(
      listOf("\"permissions.exec.x.args\" uses a parameter both as {name} and as {name...}, so Nikol leaves the command out"),
      manifestProblems("""{"permissions":{"exec":{"x":{"program":"sh","args":["{a}","{a...}"]}}}}"""),
    )
    assertEquals(emptyList(), manifestProblems("""{"permissions":{"exec":{"x":{"program":"sh","args":["{a...}","--","{b}"]}}}}"""))
  }

  @Test
  fun reportsCommandsOfTheWrongShape() {
    assertEquals(
      listOf(
        "\"permissions.exec.a\" must be an object with \"program\" and \"args\"",
        "unknown field \"permissions.exec.b.shell\"",
        "\"permissions.exec.b.program\" must be a program name",
        "\"permissions.exec.c.args\" must be a list of strings or \"*\"",
        "\"permissions.exec.d.args\" must be a list of strings or \"*\"",
        "\"permissions.exec.e.args\" holds more than $MAX_COMMAND_ARGS arguments",
        "\"permissions.exec\" holds the command name \"\", which must be 1 to $MAX_COMMAND_NAME visible characters",
      ),
      manifestProblems(
        """{"permissions":{"exec":{
          "a":"git",
          "b":{"shell":true},
          "c":{"program":"git","args":"all"},
          "d":{"program":"git","args":["log",3]},
          "e":{"program":"git","args":[${(0..MAX_COMMAND_ARGS).joinToString(",") { "\"a\"" }}]},
          "":{"program":"git"}
        }}}""",
      ),
    )
    assertEquals(emptyList(), manifestProblems("""{"permissions":{"exec":{"status":{"program":"git","args":["status"]},"git":{"program":"git","args":"*"},"date":{"program":"date"}}}}"""))
    val many = (0..MAX_EXEC_PERMISSIONS).joinToString(",") { "\"c$it\":{\"program\":\"date\"}" }
    assertEquals(
      listOf("\"permissions.exec\" names more than $MAX_EXEC_PERMISSIONS commands, and Nikol reads only the first $MAX_EXEC_PERMISSIONS"),
      manifestProblems("""{"permissions":{"exec":{$many}}}"""),
    )
  }

  // A warning leaves the exit code alone: a lens may need a program with any arguments, and the docs say what that gives it.
  @Test
  fun warnsOfACommandThatTakesAnyArguments() {
    files.lens("repo", """{"slot":"popup","permissions":{"exec":{"status":{"program":"git","args":["status"]},"any":{"program":"git","args":"*"}}}}""", "main.js")
    assertEquals(
      listOf(
        LintProblem("repo/manifest.json", "the command \"any\" runs git with any arguments, which most programs can turn into running any command; list its arguments instead", warning = true),
      ),
      lint(),
    )
  }

  @Test
  fun reportsACommandOrAPartTheManifestDoesNotDeclare() {
    files.lens("repo", GIT_LOG)
    files.texts["/lenses/repo/main.js"] = """
      nikol.exec("log", {});
      nikol.exec('ps', {});
      nikol.exec(command, {});
      const page = ui.webview("page", { url: "https://example.com" });
      /^ref: (.+)$/.exec(text, "sh");
    """
    assertEquals(
      listOf(
        undeclared("ps"),
        LintProblem("repo/main.js", "draws ui.webview, which Nikol draws only for a lens with \"permissions.webview\": true"),
      ),
      lint(),
    )
  }

  // A name no manifest can hold would otherwise be printed in full, twice, for each file that calls it.
  @Test
  fun aCommandNameTooLongForAManifestIsReportedWithoutIt() {
    files.lens("repo", GIT_LOG)
    files.texts["/lenses/repo/main.js"] = """nikol.exec("${"c".repeat(MAX_COMMAND_NAME + 1)}");"""
    assertEquals(
      listOf(LintProblem("repo/main.js", "calls a command whose name is longer than $MAX_COMMAND_NAME characters, which no manifest can name")),
      lint(),
    )
  }

  @Test
  fun reportsParametersACommandDoesNotTake() {
    files.lens(
      "repo",
      """{"permissions":{"exec":{"start":{"program":"docker","args":["start","--","{id}"]},"ps":{"program":"docker","args":["ps"]},"git":{"program":"git","args":"*"}}}}""",
    )
    files.texts["/lenses/repo/main.js"] = """
      nikol.exec("start", { id }, { id: `act:${'$'}{id}` });
      nikol.exec("start", { id: container.id, force: true });
      nikol.exec("start", {});
      nikol.exec("start");
      nikol.exec("start", ["start", id]);
      nikol.exec("start", params);
      nikol.exec("start", { ...params });
      nikol.exec("ps");
      nikol.exec("git", ["log"]);
      nikol.exec("git", { args: "log" });
    """
    assertEquals(
      listOf(
        "passes \"force\" to the command \"start\", which has no such parameter",
        "calls the command \"start\" without the parameter \"id\"",
        "passes a list of arguments to the command \"start\", which takes parameters",
        "passes parameters to the command \"git\", which takes a list of arguments",
      ).map { LintProblem("repo/main.js", it) },
      lint().orEmpty().filter { !it.warning },
    )
  }

  private fun undeclared(command: String, file: String = "repo/main.js") =
    LintProblem(
      file,
      "calls the command \"$command\", which \"permissions.exec\" in manifest.json does not name, so Nikol refuses it; name it there with its program and arguments, " +
        "such as \"$command\": { \"program\": \"<program>\", \"args\": [\"<argument>\", \"{parameter}\"] }",
    )

  @Test
  fun reportsExecImportedFromNikolOrTakenFromIt() {
    files.lens("repo", GIT_LOG)
    files.texts["/lenses/repo/main.js"] = """
      import { register, exec, ui } from "nikol";
      import { exec as start } from "nikol";
      const { exec: run } = nikol;
      exec("log");
      exec("date", []);
      start("rsync", ["-a"]);
      run("uptime", []);
    """
    assertEquals(listOf(undeclared("date"), undeclared("rsync"), undeclared("uptime")), lint())
  }

  @Test
  fun reportsAProgramNamedByAConstant() {
    files.lens("repo", GIT_LOG)
    files.texts["/lenses/repo/main.js"] = """
      const LOG = "log";
      const PS = 'ps';
      nikol.exec(LOG);
      nikol.exec(PS);
      nikol.exec(command, {});
    """
    assertEquals(listOf(undeclared("ps")), lint())
  }

  @Test
  fun reportsAProgramRunInAFileTheLensImports() {
    files.lens("repo", """{"main":"src/main.js"}""")
    files.texts["/lenses/repo/src/main.js"] = """import { list } from "./lib/docker.js"; import "../outside.js"; nikol.register({});"""
    files.texts["/lenses/repo/src/lib/docker.js"] = """import { DOCKER } from "./names.js"; export const list = () => nikol.exec(DOCKER, []);"""
    files.texts["/lenses/repo/src/lib/names.js"] = """export const DOCKER = "docker";"""
    assertEquals(listOf(undeclared("docker", "repo/src/lib/docker.js")), lint())
  }

  @Test
  fun readsExecDestructuredInsideAFunction() {
    files.lens("repo", "{}")
    files.texts["/lenses/repo/main.js"] = """nikol.register({ start() { const { exec: run } = nikol; run("uptime", []); } });"""
    assertEquals(listOf(undeclared("uptime")), lint())
  }

  // A constant of another file is not in scope there: a parameter by the same name would otherwise take its value.
  @Test
  fun takesAConstantOnlyFromItsOwnFileOrAnImport() {
    files.lens("repo", "{}")
    files.texts["/lenses/repo/main.js"] = """import "./names.js"; const start = (program) => nikol.exec(program, []);"""
    files.texts["/lenses/repo/names.js"] = """const program = "foo";"""
    assertEquals(emptyList(), lint())
  }

  // Only a call that reaches Nikol's exec is read: a regular expression's exec, or a function of the lens's own by that name, runs nothing.
  @Test
  fun leavesOtherFunctionsNamedExecAlone() {
    files.lens("repo", "{}")
    files.texts["/lenses/repo/main.js"] = """
      function exec(pattern, text) { return pattern.exec(text); }
      exec(/x/, "sh");
      /^ref: (.+)$/.exec(text, "sh");
      helpers.exec("sh");
    """
    assertEquals(emptyList(), lint())
  }

  @Test
  fun reportsATerminalInALensThatRunsNoProgram() {
    files.lens("shell", "{}")
    files.texts["/lenses/shell/main.js"] = """ui.terminal("t");"""
    assertEquals(
      listOf(LintProblem("shell/main.js", "draws ui.terminal, which Nikol draws only for a lens that names commands in \"permissions.exec\"")),
      lint(),
    )
  }
}
