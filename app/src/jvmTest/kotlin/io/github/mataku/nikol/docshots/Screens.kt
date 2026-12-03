package io.github.mataku.nikol.docshots

import io.github.mataku.nikol.terminal.GridSize

private const val ESC = "\u001b["
private const val RESET = "${ESC}0m"
private const val BOLD = "${ESC}1m"
private const val DIM = "${ESC}2m"

private fun fg(color: Int) = "$ESC${if (color < 8) 30 + color else 90 + color - 8}m"

private const val RED = 1
private const val GREEN = 2
private const val YELLOW = 3
private const val BLUE = 4
private const val MAGENTA = 5
private const val CYAN = 6
private const val BRIGHT_BLACK = 8

/** Lines joined for a terminal, which needs a carriage return to start each line at the left edge. */
private fun lines(vararg lines: String) = lines.joinToString("\r\n")

/**
 * Moves the cursor [linesUp] lines up to [column] (from 1), as an agent's TUI leaves it in its input line rather than after the last thing it drew.
 * Counted from the bottom rather than as a row from the top, since lines longer than the terminal wrap and push the rows down.
 */
private fun cursorUp(linesUp: Int, column: Int) = "$ESC${linesUp}A\r$ESC${column - 1}C"

private const val HIDE_CURSOR = "${ESC}?25l"

private fun prompt(folder: String, branch: String) = "${fg(CYAN)}$folder$RESET on ${fg(MAGENTA)}$branch$RESET ${fg(GREEN)}❯$RESET "

private fun rule(size: GridSize) = "$DIM${"─".repeat(size.cols)}$RESET"

/** A fish prompt after a git log and a status, in the colors git uses. */
fun shellScreen(folder: String, branch: String): (GridSize) -> String = {
  lines(
    prompt(folder, branch) + "git log --oneline -5",
    "${fg(YELLOW)}a6db54a$RESET ${fg(YELLOW)}($RESET${fg(CYAN)}HEAD$RESET ${fg(YELLOW)}->$RESET ${fg(GREEN)}$branch$RESET${fg(YELLOW)})$RESET Merge pull request #59",
    "${fg(YELLOW)}a2a53c3$RESET build: treat Kotlin compiler warnings as errors",
    "${fg(YELLOW)}493783b$RESET test(state): restore idle workers on a fixed clock",
    "${fg(YELLOW)}fd18a53$RESET Merge pull request #57 from feature/pane-header",
    "${fg(YELLOW)}c97b85a$RESET feat(ui): show a header with place and branch over each pane",
    prompt(folder, branch) + "git status --short",
    " ${fg(RED)}M$RESET app/src/jvmMain/kotlin/io/github/mataku/nikol/ui/FindBar.kt",
    "${fg(RED)}??$RESET app/src/jvmTest/kotlin/io/github/mataku/nikol/ui/FindBarTest.kt",
    prompt(folder, branch),
  )
}

/** A Claude Code conversation that is working on a change. */
fun claudeCodeScreen(task: String, working: Boolean): (GridSize) -> String = { size ->
  lines(
    "$BOLD${fg(BRIGHT_BLACK)}>$RESET $task",
    "",
    "${fg(GREEN)}⏺$RESET I'll look at how the terminal view handles keys before adding the find bar.",
    "",
    "${fg(GREEN)}⏺$RESET ${BOLD}Read$RESET(app/src/jvmMain/kotlin/io/github/mataku/nikol/ui/TerminalView.kt)",
    "  $DIM⎿  Read 412 lines$RESET",
    "",
    "${fg(GREEN)}⏺$RESET ${BOLD}Update$RESET(app/src/jvmMain/kotlin/io/github/mataku/nikol/ui/FindBar.kt)",
    "  $DIM⎿  Updated FindBar.kt with 48 additions and 6 removals$RESET",
    "",
    "${fg(GREEN)}⏺$RESET ${BOLD}Bash$RESET(./gradlew :app:jvmTest --tests '*FindBar*')",
    "  $DIM⎿  BUILD SUCCESSFUL in 21s$RESET",
    "",
    if (working) "${fg(YELLOW)}✶$RESET ${fg(YELLOW)}Writing the test for an empty query…$RESET $DIM(esc to interrupt)$RESET" else "${fg(GREEN)}⏺$RESET The find bar now opens with ⌘F and searches the scrollback.",
    "",
    rule(size),
    "$BOLD>$RESET ",
    rule(size),
    "  $DIM? for shortcuts$RESET",
  ) + cursorUp(2, 3)
}

/** An entry agent in Claude Code that has handed the change to an implement worker and its review to a Codex worker, and sent the finding back. */
fun orchestratorScreen(task: String): (GridSize) -> String = { size ->
  fun bash(command: String, vararg output: String) = listOf("${fg(GREEN)}⏺$RESET ${BOLD}Bash$RESET($command)") + output.mapIndexed { i, line -> "${if (i == 0) "  $DIM⎿  " else "     $DIM"}$line$RESET" } + ""
  lines(
    "$BOLD${fg(BRIGHT_BLACK)}>$RESET $task",
    "",
    "${fg(GREEN)}⏺$RESET I'll have an implement worker write the find bar, then a Codex worker review it.",
    "",
    *bash("nikol agent start --role implement --dir . --prompt-file find-bar.md", "run 1 (tab 8)").toTypedArray(),
    *bash("nikol agent wait 1", "Added FindBar.kt and FindBarTest.kt; :app:jvmTest passes.").toTypedArray(),
    *bash("nikol agent start --role review --dir . --prompt-file review.md", "run 2 (tab 9)").toTypedArray(),
    *bash("nikol agent wait 2", "1 finding: an empty query selects the whole scrollback.").toTypedArray(),
    *bash("nikol agent send 1 -", "(No content)").toTypedArray(),
    "${fg(YELLOW)}✶$RESET ${fg(YELLOW)}Waiting for run 1 to fix the empty query…$RESET $DIM(esc to interrupt)$RESET",
    "",
    rule(size),
    "$BOLD>$RESET ",
    rule(size),
    "  $DIM? for shortcuts$RESET",
  ) + cursorUp(2, 3)
}

/** A Claude Code conversation that waits for permission to run a command. */
fun claudeCodeAskingScreen(): (GridSize) -> String = { size ->
  lines(
    "$BOLD${fg(BRIGHT_BLACK)}>$RESET Update the landing page copy and rebuild",
    "",
    "${fg(GREEN)}⏺$RESET ${BOLD}Update$RESET(src/pages/index.astro)",
    "  $DIM⎿  Updated index.astro with 12 additions and 9 removals$RESET",
    "",
    rule(size),
    " ${BOLD}Bash command$RESET",
    "",
    "   npm run build",
    "   ${DIM}Build the site$RESET",
    "",
    " Do you want to proceed?",
    " ${fg(BLUE)}❯$RESET ${fg(BLUE)}1. Yes$RESET",
    "   2. Yes, and don't ask again for npm run build commands",
    "   3. No, and tell Claude what to do differently",
  ) + HIDE_CURSOR
}

/** A Codex conversation that finished a review. */
fun codexScreen(task: String): (GridSize) -> String = { _ ->
  lines(
    "${fg(BRIGHT_BLACK)}›$RESET $task",
    "",
    "${BOLD}•$RESET Explored",
    "  $DIM└$RESET Read FindBar.kt, TerminalView.kt, FindBarTest.kt",
    "",
    "${BOLD}•$RESET The change looks right. Two points:",
    "",
    "  1. ${BOLD}FindBar.kt:88$RESET closes the bar on Escape but leaves the highlight until the next frame.",
    "  2. ${BOLD}FindBarTest.kt$RESET has no case for a query that matches nothing.",
    "",
    "  Neither blocks the change.",
    "",
    "${fg(BRIGHT_BLACK)}›$RESET ",
    "",
    "  ${DIM}⏎ send   ⇧⏎ newline   ⌃C quit$RESET",
  ) + cursorUp(2, 3)
}
