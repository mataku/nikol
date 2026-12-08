package io.github.mataku.nikol.app.ui.mac

import java.awt.Desktop
import javax.swing.SwingUtilities

object AppMenuHandlers {
  // Without a quit handler, Cmd+Q and the app menu may end the JVM directly and skip app.quit, which closes the shells first.
  fun install(onQuit: (otherWay: Boolean) -> Unit, onAbout: () -> Unit, onSettings: () -> Unit) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
      desktop.setQuitHandler { _, response ->
        response.cancelQuit()
        val otherWay = QuitMenu.optionHeld()
        SwingUtilities.invokeLater { onQuit(otherWay) }
      }
    }
    if (desktop.isSupported(Desktop.Action.APP_ABOUT)) {
      desktop.setAboutHandler { SwingUtilities.invokeLater(onAbout) }
    }
    if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
      desktop.setPreferencesHandler { SwingUtilities.invokeLater(onSettings) }
    }
  }
}
