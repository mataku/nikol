package io.github.mataku.nikol

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.process.PtyProcess
import io.github.mataku.nikol.process.loginShell
import io.github.mataku.nikol.session.SessionHost
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import io.github.mataku.nikol.ui.AwtClipboard
import io.github.mataku.nikol.ui.LatencyProbe
import io.github.mataku.nikol.ui.PasteConfirmation
import io.github.mataku.nikol.ui.SIDEBAR_WIDTH
import io.github.mataku.nikol.ui.ShortcutList
import io.github.mataku.nikol.ui.Sidebar
import io.github.mataku.nikol.ui.TerminalView
import io.github.mataku.nikol.ui.cells
import io.github.mataku.nikol.ui.opaque
import io.github.mataku.nikol.ui.rememberGlyphs
import io.github.mataku.nikol.ui.terminalInset
import java.awt.Desktop
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities

fun main() {
  val theme = Theme.DEFAULT
  val command = System.getenv("NIKOL_COMMAND")
  val host = SessionHost(theme) { newShell(command) }
  val store = AppStore(host, AwtClipboard()) { SwingUtilities.invokeLater(it) }
  val probe = LatencyProbe.fromEnvironment()
  routeQuitToCommand(store)

  application {
    val state by store.state.collectAsState()
    if (state.quitting) LaunchedEffect(Unit) { exitApplication() }
    Window(
      onCloseRequest = { store.run(Command.Quit) },
      title = state.active?.let { state.terminals[it]?.title }?.ifEmpty { null } ?: "nikol",
      state = rememberWindowState(size = DpSize(1050.dp + SIDEBAR_WIDTH, 716.dp)),
      alwaysOnTop = probe != null || command != null,
    ) {
      val glyphs = rememberGlyphs()
      val inset = terminalInset()
      var started by remember { mutableStateOf(false) }
      if (probe != null) LaunchedEffect(Unit) { probe.run(window) { store.run(Command.Quit) } }
      DisposableEffect(window) {
        val focus = object : WindowAdapter() {
          override fun windowGainedFocus(e: WindowEvent) = store.run(Command.WindowFocus(true))

          override fun windowLostFocus(e: WindowEvent) = store.run(Command.WindowFocus(false))
        }
        window.addWindowFocusListener(focus)
        onDispose { window.removeWindowFocusListener(focus) }
      }
      Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().background(Color(opaque(theme.background)))) {
          Sidebar(state, theme, store::run, Modifier.width(SIDEBAR_WIDTH).fillMaxHeight())
          Box(
            Modifier
              .weight(1f)
              .fillMaxHeight()
              .onSizeChanged {
                if (!started) {
                  started = true
                  store.run(Command.CreateWorkspace(glyphs.cells(inset).gridFor(it.width, it.height)))
                }
              },
          ) {
            val active = state.active
            val session = active?.let(host::session)
            if (session != null) {
              key(active) {
                TerminalView(session, glyphs, theme, probe, store::run, Modifier.fillMaxSize(), takesFocus = !state.showingShortcuts)
              }
            }
          }
        }
        if (state.showingShortcuts) ShortcutList(theme, store::run)
      }
      state.pendingPaste?.let { PasteConfirmation(it, theme, store::run) }
    }
  }
}

// Without a handler, Cmd+Q and the app menu may end the JVM directly and skip app.quit, which closes the shells first.
private fun routeQuitToCommand(store: AppStore) {
  if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.APP_QUIT_HANDLER)) return
  Desktop.getDesktop().setQuitHandler { _, response ->
    response.cancelQuit()
    SwingUtilities.invokeLater { store.run(Command.Quit) }
  }
}

private fun newShell(command: String?): PtyProcess {
  val shell = loginShell()
  val argv = if (command != null) listOf("/bin/zsh", "-f", "-c", command) else listOf(shell, "-l")
  return PtyProcess(argv, shellEnvironment(System.getenv(), shell), System.getProperty("user.home"))
}
