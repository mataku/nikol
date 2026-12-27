package io.github.mataku.nikol.lens.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class LensCommandsTest {
  private val permissions = LensPermissions(
    commands = mapOf(
      "ps" to LensCommand("docker", listOf("ps", "--format", "{{json .}}")),
      "start" to LensCommand("docker", listOf("start", "--", "{id}")),
      "ls" to LensCommand("git", listOf("-C", "{root}", "ls-files")),
      "view" to LensCommand("viewer", listOf("--tty", "{tty}")),
      "git" to LensCommand("git", null),
      "roots" to LensCommand("sh", listOf("-c", "script", "sh", "{folders...}", "--", "{last}")),
      "new" to LensCommand("git", listOf("switch", "-c", "{name}"), "{dir}"),
      "here" to LensCommand("git", listOf("-C", "{dir}", "status"), "{dir}"),
      "notes" to LensCommand("ls", emptyList(), "~/notes"),
      "anyIn" to LensCommand("git", null, "/srv/repo"),
    ),
  )

  private fun run(name: String, args: List<String>? = null, params: Map<String, String?>? = null, ttys: Set<String> = emptySet()) =
    commandRun(permissions, name, args, params?.mapValues { ParamValue.One(it.value) }, ttys = ttys)

  private fun refusal(name: String, args: List<String>? = null, params: Map<String, String?>? = null, ttys: Set<String> = emptySet()) =
    assertIs<CommandRun.Refused>(run(name, args, params, ttys)).error

  @Test
  fun aCommandWithoutParametersRunsAsWritten() {
    assertEquals(CommandRun.Run("docker", listOf("ps", "--format", "{{json .}}")), run("ps"))
    assertEquals(CommandRun.Run("docker", listOf("ps", "--format", "{{json .}}")), run("ps", params = emptyMap()))
  }

  @Test
  fun aParameterBecomesOneArgumentAsItIs() {
    assertEquals(CommandRun.Run("docker", listOf("start", "--", "a b; rm -rf ~")), run("start", params = mapOf("id" to "a b; rm -rf ~")))
  }

  @Test
  fun aCommandRunsInTheFolderTheLensPassesOrTheManifestWrites() {
    assertEquals(CommandRun.Run("git", listOf("switch", "-c", "feature/x"), "/Users/me/src/nikol"), run("new", params = mapOf("name" to "feature/x", "dir" to "/Users/me/src/nikol")))
    assertEquals(CommandRun.Run("git", listOf("-C", "/a b", "status"), "/a b"), run("here", params = mapOf("dir" to "/a b")))
    assertEquals(CommandRun.Run("ls", emptyList(), "~/notes"), run("notes"))
    assertEquals(CommandRun.Run("git", listOf("log"), "/srv/repo"), run("anyIn", args = listOf("log")))
    assertEquals(CommandRun.Run("docker", listOf("start", "--", "a")), run("start", params = mapOf("id" to "a")))
  }

  @Test
  fun aFolderThatIsNotAnAbsolutePathOrIsMissingIsRefused() {
    assertEquals(INVALID_PARAMS, refusal("new", params = mapOf("name" to "x")))
    for (folder in listOf("src/nikol", "~/src/nikol", "", "-C", "/tmp/a\nb", "/" + "a".repeat(MAX_PARAM_CHARS))) {
      assertEquals(INVALID_PARAMS, refusal("new", params = mapOf("name" to "x", "dir" to folder)), folder)
    }
    assertEquals(INVALID_PARAMS, refusal("new", params = mapOf("name" to "x", "dir" to null)))
    assertEquals(INVALID_PARAMS, refusal("notes", params = mapOf("dir" to "/tmp")))
  }

  @Test
  fun theEventRepeatsTheFolderPassed() {
    assertEquals(
      mapOf("command" to JsonPrimitive("new"), "params" to JsonObject(mapOf("name" to JsonPrimitive("x"), "dir" to JsonPrimitive("/tmp")))),
      execCall(permissions, "new", JsonObject(mapOf("name" to JsonPrimitive("x"), "dir" to JsonPrimitive("/tmp")))),
    )
  }

  @Test
  fun aCommandTheManifestDoesNotNameIsRefused() {
    assertEquals(PERMISSION_DENIED, refusal("rm", params = emptyMap()))
    assertEquals(PERMISSION_DENIED, refusal("docker", args = listOf("ps")))
  }

  @Test
  fun aMissingAnExtraOrANonTextParameterIsRefused() {
    assertEquals(INVALID_PARAMS, refusal("start"))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "abc", "force" to "1")))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to null)))
  }

  @Test
  fun aListOfArgumentsGoesOnlyToACommandThatTakesAny() {
    assertEquals(INVALID_PARAMS, refusal("start", args = listOf("start", "x")))
    assertEquals(CommandRun.Run("git", listOf("-c", "alias.x=!sh", "x")), run("git", args = listOf("-c", "alias.x=!sh", "x")))
    assertEquals(CommandRun.Run("git", emptyList()), run("git"))
    assertEquals(INVALID_PARAMS, refusal("git", params = mapOf("x" to "y")))
  }

  // Before a `--`, a value starting with a dash would be read as an option, such as `--upload-pack=<command>`.
  @Test
  fun aValueThatLooksLikeAnOptionIsRefused() {
    assertEquals(INVALID_PARAMS, refusal("ls", params = mapOf("root" to "--exec-path=/tmp")))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "-f")))
  }

  @Test
  fun aValueWithControlCharactersOrTooLongIsRefused() {
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "a\nb")))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "a\u0000b")))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "a\u009bb")))
    assertEquals(INVALID_PARAMS, refusal("start", params = mapOf("id" to "a".repeat(MAX_PARAM_CHARS + 1))))
    assertIs<CommandRun.Run>(run("start", params = mapOf("id" to "a".repeat(MAX_PARAM_CHARS))))
  }

  // Another tab's terminal would give the program the keys typed there, such as a password.
  @Test
  fun aDeviceIsRefusedUnlessItIsATerminalOfTheLens() {
    val own = setOf("/dev/ttys004")
    assertEquals(CommandRun.Run("viewer", listOf("--tty", "/dev/ttys004")), run("view", params = mapOf("tty" to "/dev/ttys004"), ttys = own))
    assertEquals(INVALID_PARAMS, refusal("view", params = mapOf("tty" to "/dev/ttys001"), ttys = own))
    assertEquals(INVALID_PARAMS, refusal("view", params = mapOf("tty" to "/dev/null"), ttys = own))
    assertEquals(INVALID_PARAMS, refusal("view", params = mapOf("tty" to "/dev"), ttys = own))
  }

  @Test
  fun aDeviceIsFoundHoweverItsPathIsWritten() {
    val own = setOf("/dev/ttys004")
    listOf("//dev/ttys001", "/./dev/ttys001", "/tmp/../dev/ttys001", "/dev/./ttys001", "/dev//ttys001").forEach {
      assertEquals(INVALID_PARAMS, refusal("view", params = mapOf("tty" to it), ttys = own), it)
    }
    assertIs<CommandRun.Run>(run("view", params = mapOf("tty" to "/dev//ttys004"), ttys = own))
  }

  // The startup disk ignores case, so /DEV/ttys001 opens another tab's terminal.
  @Test
  fun aDeviceIsFoundWhateverTheCaseOfItsPath() {
    val own = setOf("/dev/ttys004")
    listOf("/DEV/ttys001", "/Dev/fd/0", "/dEv/TTYS004x").forEach { assertEquals(INVALID_PARAMS, refusal("view", params = mapOf("tty" to it), ttys = own), it) }
    assertIs<CommandRun.Run>(run("view", params = mapOf("tty" to "/DEV/TTYS004"), ttys = own))
  }

  // Another parameter may move the program to another folder, such as git's -C, so a relative path is not read against home alone.
  @Test
  fun aRelativePathThatCouldReachTheDevicesIsRefused() {
    listOf("dev/ttys001", "./dev/ttys001", "Dev/ttys001", "x/../dev/ttys001", "../x/y").forEach {
      assertEquals(INVALID_PARAMS, refusal("ls", params = mapOf("root" to it)), it)
    }
  }

  private fun call(json: String) = commandRun(permissions, Json.parseToJsonElement(json).jsonObject, ttys = emptySet())

  @Test
  fun aCallIsReadAsTheBootstrapScriptSendsIt() {
    assertEquals(CommandRun.Run("docker", listOf("start", "--", "abc")), call("""{"id":"a","command":"start","params":{"id":"abc"}}"""))
    assertEquals(CommandRun.Run("git", listOf("log")), call("""{"id":"a","command":"git","args":["log"]}"""))
    assertEquals(CommandRun.Run("docker", listOf("ps", "--format", "{{json .}}")), call("""{"id":"a","command":"ps"}"""))
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"id":"a","command":"start","params":null}""")).error)
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"id":"a","command":"start","params":{"id":null}}""")).error)
    assertEquals(PERMISSION_DENIED, assertIs<CommandRun.Refused>(call("""{"id":"a","command":"rm","params":null}""")).error)
  }

  @Test
  fun aPathOutsideTheDevicesPasses() {
    assertIs<CommandRun.Run>(run("ls", params = mapOf("root" to "/Users/me/src/devtools")))
    assertIs<CommandRun.Run>(run("ls", params = mapOf("root" to "src/dev")))
    assertIs<CommandRun.Run>(run("start", params = mapOf("id" to "dev")))
  }

  @Test
  fun theEventRepeatsTheCommandAndTheValuesOfItsParameters() {
    val given = Json.parseToJsonElement("""{"id":"a1","force":"yes","other":null}""")
    assertEquals("""{"command":"start","params":{"id":"a1"}}""", JsonObject(execCall(permissions, "start", given)).toString())
    assertEquals("""{"command":"ps","params":null}""", JsonObject(execCall(permissions, "ps", null)).toString())
    assertEquals("""{"command":"git","params":null}""", JsonObject(execCall(permissions, "git", Json.parseToJsonElement("""["log"]"""))).toString())
    assertEquals("""{"command":"rm","params":null}""", JsonObject(execCall(permissions, "rm", given)).toString())
  }

  // What the lens passed beyond the command is left out, so that the event stays as small as the command allows.
  @Test
  fun theEventCutsWhatTheCommandCannotTake() {
    val long = "x".repeat(MAX_PARAM_CHARS + 10)
    val given = Json.parseToJsonElement("""{"id":"$long"}""")
    assertEquals(MAX_PARAM_CHARS, (execCall(permissions, "start", given)["params"] as JsonObject).getValue("id").jsonPrimitive.content.length)
    assertEquals("c".repeat(MAX_COMMAND_NAME), execCall(permissions, "c".repeat(MAX_COMMAND_NAME * 2), null).getValue("command").jsonPrimitive.content)
  }

  @Test
  fun theEventRepeatsNoMoreThanItsShareOfValues() {
    val names = (0 until 16).map { "p$it" }
    val many = LensPermissions(mapOf("many" to LensCommand("echo", names.map { "{$it}" })))
    val given = JsonObject(names.associateWith { JsonPrimitive("x".repeat(MAX_PARAM_CHARS)) })
    val echoed = execCall(many, "many", given)["params"] as JsonObject
    assertEquals(MAX_ECHOED_CHARS / MAX_PARAM_CHARS, echoed.values.count { it is JsonPrimitive && it !is JsonNull })
    assertEquals(names, echoed.keys.toList())
  }

  @Test
  fun aListParameterBecomesOneArgumentForEachValue() {
    assertEquals(
      CommandRun.Run("sh", listOf("-c", "script", "sh", "/a b", "/c", "--", "x")),
      call("""{"command":"roots","params":{"folders":["/a b","/c"],"last":"x"}}"""),
    )
    assertEquals(CommandRun.Run("sh", listOf("-c", "script", "sh", "--", "x")), call("""{"command":"roots","params":{"folders":[],"last":"x"}}"""))
  }

  @Test
  fun eachValueOfAListIsCheckedAsOneValueIs() {
    for (folders in listOf("""["/a","-c"]""", """["/a","/dev/ttys001"]""", """["/a",null]""", """["/a",{}]""")) {
      assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"command":"roots","params":{"folders":$folders,"last":"x"}}""")).error, folders)
    }
  }

  @Test
  fun aListGoesOnlyWhereTheCommandTakesOne() {
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"command":"roots","params":{"folders":"/a","last":"x"}}""")).error)
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"command":"roots","params":{"folders":["/a"],"last":["x"]}}""")).error)
  }

  @Test
  fun aListHoldsAtMostItsShareOfValues() {
    val many = (0..MAX_LIST_VALUES).joinToString(",") { "\"/f$it\"" }
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(call("""{"command":"roots","params":{"folders":[$many],"last":"x"}}""")).error)
  }

  @Test
  fun theEventRepeatsAListAsAList() {
    val given = Json.parseToJsonElement("""{"folders":["/a",3],"last":"x"}""")
    assertEquals("""{"command":"roots","params":{"folders":["/a",null],"last":"x"}}""", JsonObject(execCall(permissions, "roots", given)).toString())
  }

  @Test
  fun theEventRepeatsAListOnlyForAListParameterAndWithinItsShare() {
    val nulls = List(MAX_LIST_VALUES) { "null" }.joinToString(",")
    val echoed = execCall(permissions, "roots", Json.parseToJsonElement("""{"folders":[$nulls],"last":["x"]}""")).getValue("params") as JsonObject
    assertEquals(JsonNull, echoed["last"])
    assertEquals(MAX_LIST_VALUES, (echoed.getValue("folders") as JsonArray).size)
    val long = "x".repeat(MAX_PARAM_CHARS)
    val many = List(MAX_LIST_VALUES) { "\"$long\"" }.joinToString(",")
    val cut = execCall(permissions, "roots", Json.parseToJsonElement("""{"folders":[$many],"last":"x"}""")).getValue("params") as JsonObject
    assertEquals(MAX_ECHOED_CHARS / MAX_PARAM_CHARS, (cut.getValue("folders") as JsonArray).size)
  }

  // Past the system's limit the program would fail to start with no word of why.
  @Test
  fun argumentsLongerThanTheSystemTakesAreRefused() {
    val long = "/" + "x".repeat(MAX_PARAM_CHARS - 1)
    val many = List(MAX_LIST_VALUES) { "\"$long\"" }.joinToString(",")
    val wide = LensPermissions(mapOf("wide" to LensCommand("sh", listOf("{a...}", "{b...}", "{c...}"))))
    val refused = commandRun(wide, Json.parseToJsonElement("""{"command":"wide","params":{"a":[$many],"b":[$many],"c":[$many]}}""").jsonObject, ttys = emptySet())
    assertEquals(INVALID_PARAMS, assertIs<CommandRun.Refused>(refused).error)
  }

  @Test
  fun theTextsALensPassedAreItsOwnParametersOnly() {
    fun texts(name: String, params: String) = passedTexts(permissions, name, Json.parseToJsonElement(params))
    assertEquals(listOf("/a", "/b", "x"), texts("roots", """{"folders":["/a","/b"],"last":"x","other":"y"}"""))
    assertEquals(emptyList(), texts("git", """["/dev/ttys001"]"""))
  }
}
