package io.github.mataku.nikol.lens

import io.github.mataku.nikol.terminal.visibleText

/** The most files of one lens the lint reads for the programs it runs; a lens split into more is rare, and the rest are left unread. */
private const val MAX_LINTED_MODULES = 64

// Names tried include ones that do not exist, which a file could list without end.
private const val MAX_TRIED_MODULES = 4 * MAX_LINTED_MODULES

private const val MANIFEST_FILE = "manifest.json"
private const val IDENTIFIER = """[A-Za-z_$][\w$]*"""
private val IS_IDENTIFIER = Regex(IDENTIFIER)

// Read from the text rather than from a parse: the lint has no JavaScript parser, and a lens that names its program in a way these miss is still refused when it runs.
// `[^{}]` rather than `[^}]`: the latter runs from every `{` to the next `}`, quadratic in a file of many braces, and starts a match at an outer brace.
private val IMPORTED_FROM = Regex("""\bfrom\s*["']([^"']+)["']|\bimport\s*\(?\s*["']([^"']+)["']""")
private val NAMED_IMPORTS = Regex("""\bimport\s*\{([^{}]*)\}\s*from\s*["']([^"']+)["']""")
private val NIKOL_DESTRUCTURED = Regex("""\{([^{}]*)\}\s*=\s*nikol\b""")
private val STRING_CONSTANT = Regex("""\b(?:const|let|var)\s+($IDENTIFIER)\s*=\s*(["'`])([^"'`$\n]+)\2""")

// One scan for every call, whatever name the file gave Nikol's exec: a regular expression per name would scan the file again for each.
private val CALL = Regex("""(?<![.\w$])(nikol\.exec|$IDENTIFIER)\s*\(\s*[^,()\n]*,\s*(?:(["'`])([^"'`$\n]+)\2|($IDENTIFIER)\s*[,)])""")
private val WEBVIEW_PART = Regex("""\bui\.webview\s*\(""")
private val TERMINAL_PART = Regex("""\bui\.terminal\s*\(""")

private class LensSource(val name: String, val path: String, val text: String)

/** The programs, web pages and terminals the lens's files use that its manifest does not allow, read from the main file and the files it imports. */
internal fun undeclaredProblems(folder: String, prefix: String, manifest: LensManifest, files: LensLintFiles): List<LintProblem> {
  val sources = lensSources(folder, manifest.main, files)
  val own = sources.associate { it.name to stringConstants(it.text) }
  val allowed = manifest.permissions
  return sources.flatMap { source ->
    val messages = buildList {
      programsRun(source.text, own.getValue(source.name) + importedConstants(source, own)).filter { it !in allowed.programs }.forEach {
        add("runs \"${visibleText(it)}\", which \"permissions.exec\" in $MANIFEST_FILE does not name, so Nikol refuses it")
      }
      if (!allowed.webview && WEBVIEW_PART.containsMatchIn(source.text)) add("draws ui.webview, which Nikol draws only for a lens with \"permissions.webview\": true")
      if (allowed.programs.isEmpty() && TERMINAL_PART.containsMatchIn(source.text)) add("draws ui.terminal, which Nikol draws only for a lens that names programs in \"permissions.exec\"")
    }
    messages.map { LintProblem("$prefix${source.path}", it) }
  }
}

// The files Nikol would load, by the same rules: imports resolve inside the main file's folder, with no more bytes in all than Nikol loads.
private fun lensSources(folder: String, main: String, files: LensLintFiles): List<LensSource> {
  val base = main.substringBeforeLast('/', "")
  var left = MAX_SCRIPT_BYTES
  val sources = ArrayList<LensSource>()
  val seen = HashSet<String>()
  val waiting = ArrayDeque(listOf(main.substringAfterLast('/')))
  while (waiting.isNotEmpty() && sources.size < MAX_LINTED_MODULES && seen.size < MAX_TRIED_MODULES) {
    val name = waiting.removeFirst()
    if (!seen.add(name)) continue
    val path = if (base.isEmpty()) name else "$base/$name"
    val info = files.info("$folder/$path", folder)
    if (info.state != FileState.REGULAR || info.size > left) continue
    val text = files.read("$folder/$path", left) ?: continue
    // Counted as read, not as the size seen before: a file may grow in between.
    left -= text.encodeToByteArray().size
    sources += LensSource(name, path, text)
    IMPORTED_FROM.findAll(text).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }
      .map { lensModuleName(name, it) }
      .filter { it != NIKOL_MODULE && !isRefusedModule(it) && it !in seen }
      .forEach(waiting::addLast)
  }
  return sources
}

// A name given two values is left out, since the lint cannot tell which one a call sees.
private fun stringConstants(text: String): Map<String, String> {
  val values = HashMap<String, MutableSet<String>>()
  STRING_CONSTANT.findAll(text).forEach { values.getOrPut(it.groupValues[1]) { HashSet() } += it.groupValues[3] }
  return values.filterValues { it.size == 1 }.mapValues { it.value.single() }
}

// Only names the file imports by name from another file of the lens: a constant of another file is not in scope, and a parameter by the same name would otherwise take its value.
private fun importedConstants(source: LensSource, own: Map<String, Map<String, String>>): Map<String, String> = buildMap {
  NAMED_IMPORTS.findAll(source.text).forEach { match ->
    val from = own[lensModuleName(source.name, match.groupValues[2])] ?: return@forEach
    renamed(match.groupValues[1], " as ").forEach { (name, local) -> from[name]?.let { put(local, it) } }
  }
}

private fun renamed(list: String, separator: String): List<Pair<String, String>> = list.split(',').mapNotNull { item ->
  val parts = item.split(separator, limit = 2).map { it.trim() }
  val local = parts.getOrNull(1) ?: parts[0]
  if (parts[0].isEmpty() || !local.matches(IS_IDENTIFIER)) null else parts[0] to local
}

// `nikol.exec`, and the names the file gives Nikol's exec by importing or destructuring it; a function of the lens's own called exec, or a regular expression's, is not Nikol's.
private fun programsRun(text: String, constants: Map<String, String>): List<String> {
  val callees = hashSetOf("nikol.exec")
  NAMED_IMPORTS.findAll(text).filter { it.groupValues[2] == NIKOL_MODULE }.forEach { match ->
    renamed(match.groupValues[1], " as ").filter { it.first == "exec" }.forEach { callees += it.second }
  }
  NIKOL_DESTRUCTURED.findAll(text).forEach { match -> renamed(match.groupValues[1], ":").filter { it.first == "exec" }.forEach { callees += it.second } }
  return CALL.findAll(text).filter { it.groupValues[1] in callees }
    .mapNotNull { match -> match.groupValues[3].ifEmpty { null } ?: constants[match.groupValues[4]] }
    .distinct()
    .toList()
}
