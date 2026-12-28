package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Floating
import io.github.mataku.nikol.lens.runtime.LensNode
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.io.path.writeText
import io.github.mataku.nikol.lens.runtime.LensLog
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AppLensesTest {
  private val root = Files.createTempDirectory("nikol-app-lenses")

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  private fun stateThreads(): List<Thread> = Thread.getAllStackTraces().keys.filter { it.name.startsWith("nikol-lens-state") }

  // The thread that builds the lenses' state would otherwise run on after close, with every collector on it, for each AppLenses made in a process.
  @Test
  fun closingEndsTheThreadThatBuildsTheLensesState() {
    val before = stateThreads().toSet()
    val folders = LensFolders(root.resolve("lenses").createDirectories(), root.resolve("bundled"), root.resolve("data"))
    val lenses = AppLenses(MutableStateFlow(AppState()), { null }, AgentSessions.NONE, root, LensLog(root.resolve("lenses.log")), {}, folders, execPath = { "/usr/bin:/bin" })
    val started = stateThreads() - before
    assertEquals(1, started.size)
    lenses.close()
    started.single().join(5_000)
    assertEquals(false, started.single().isAlive)
  }

  // The app's part of an action's question: it shows where a popup shows, and whatever takes it off the screen answers it with nothing.
  // The first question is shown and closed in one step, as a key typed ahead does: followed change by change, that close was never seen, and the action waited for good.
  @Test
  fun anActionsQuestionShowsAndClosingItAnswersWithNothingEvenWhenClosedAtOnce() {
    val folders = LensFolders(root.resolve("lenses").createDirectories(), root.resolve("bundled"), root.resolve("data"))
    folders.actions.createDirectories().resolve("ask.js").writeText(
      """
        nikol.action({
          async run() {
            const first = await nikol.input({ placeholder: "first" });
            const second = await nikol.input({ placeholder: "second" });
            nikol.clipboard.write(first + "/" + second);
          },
        });
      """,
    )
    val state = MutableStateFlow(AppState())
    val commands = MutableStateFlow(emptyList<Command>())
    var closedAtOnce = false
    fun floating(floating: Floating?) = state.update { it.copy(overlays = it.overlays.copy(floating = floating)) }
    val lenses = AppLenses(state, { null }, AgentSessions.NONE, root, LensLog(root.resolve("lenses.log")), { command ->
      when (command) {
        is Command.ShowActionQuestion -> {
          floating(Floating.ActionQuestion(command.run))
          if (!closedAtOnce) {
            closedAtOnce = true
            floating(null)
          }
        }
        is Command.HideActionQuestion -> if (state.value.overlays.actionQuestion == command.run) floating(null)
        else -> Unit
      }
      commands.update { it + command }
    }, folders, execPath = { "/usr/bin:/bin" })
    try {
      runBlocking {
        withTimeout(20_000) {
          lenses.actions.listed.first { it.isNotEmpty() }
          lenses.actions.run("ask")
          // The second question: the first was answered with nothing by the close. Waited for by its command, since the state shows the first one too, until its close a moment later.
          commands.first { list -> list.count { it is Command.ShowActionQuestion } == 2 }
          val second = state.value.overlays.actionQuestion!!
          val asked = lenses.actions.question.first { it?.number == second }!!
          assertEquals("second", ((asked.tree as LensNode.Column).children.single() as LensNode.TextField).placeholder)
          lenses.actions.input(second, "key", JsonObject(mapOf("key" to JsonPrimitive("enter"))))
          state.first { it.overlays.actionQuestion == null }
          commands.first { list -> list.any { it is Command.WriteClipboard } }
        }
      }
      val seen = commands.value
      assertEquals(listOf(Command.WriteClipboard("null/")), seen.filterIsInstance<Command.WriteClipboard>())
      assertEquals(2, seen.count { it is Command.ShowActionQuestion })
      assertEquals(emptyList(), seen.filterIsInstance<Command.ShowLensNotice>())
    } finally {
      lenses.close()
    }
  }

  // The header lens draws one button for each item of state.header.items, so without them the tab bar has no button, the Scheduler's included.
  @Test
  fun theHeaderLensIsToldWhatItsButtonsOpen() {
    val folders = LensFolders(root.resolve("lenses").createDirectories(), root.resolve("bundled"), root.resolve("data"))
    val lenses = AppLenses(MutableStateFlow(AppState()), { null }, AgentSessions.NONE, root, LensLog(root.resolve("lenses.log")), {}, folders, execPath = { "/usr/bin:/bin" })
    try {
      val buttons = runBlocking {
        withTimeout(20_000) {
          lenses.header.panel.first { panel -> (panel?.tree as? LensNode.Row)?.children?.isNotEmpty() == true }!!.tree as LensNode.Row
        }
      }
      assertEquals(SCHEDULER_HEADER_ID, (buttons.children.last() as LensNode.HeaderButton).id)
    } finally {
      lenses.close()
    }
  }
}
