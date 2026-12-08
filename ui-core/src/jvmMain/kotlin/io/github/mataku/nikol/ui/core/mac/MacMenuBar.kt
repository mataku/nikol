package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.ui.core.menu.MenuBarModel
import io.github.mataku.nikol.ui.core.menu.MenuEntry
import io.github.mataku.nikol.ui.core.menu.WindowAction
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/** [shortcutOf] turns a chord into the toolkit's key, which the caller knows as it reads keys, as the shortcut recorder leaves that to its caller too. */
data class MenuBarContent<A>(val model: MenuBarModel<A>, val onAction: (A) -> Unit, val shortcutOf: (KeyChord) -> KeyShortcut?) {
  @Composable
  internal fun FrameWindowScope.Show() {
    MenuBar {
      for (menu in model.menus) {
        Menu(menuText(menu.title)) {
          for (entry in menu.entries) {
            when (entry) {
              is MenuEntry.Item -> Item(menuText(entry.title), shortcut = entry.shortcut?.let(shortcutOf), onClick = { onAction(entry.action) })
              is MenuEntry.WindowItem -> Item(menuText(entry.title), shortcut = entry.shortcut?.let(shortcutOf), onClick = { perform(window, entry.action) })
              MenuEntry.Separator -> Separator()
            }
          }
        }
      }
    }
  }
}

/** The menus every window of the app shows, so that they stay in the screen's menu bar while another of its windows is in front. */
val LocalMenuBar = compositionLocalOf<MenuBarContent<*>?> { null }

@Composable
fun FrameWindowScope.AppMenuBar() {
  val content = LocalMenuBar.current ?: return
  with(content) { Show() }
  DisposableEffect(window) {
    WindowsMenu.install()
    val front = object : WindowAdapter() {
      override fun windowActivated(e: WindowEvent) = WindowsMenu.install()
    }
    window.addWindowListener(front)
    onDispose { window.removeWindowListener(front) }
  }
}

// Swing reads a title that starts with <html> as markup, and a menu can show names that came from programs, such as a workspace's directory.
internal fun menuText(title: String): String = if (title.startsWith("<html>", ignoreCase = true)) " $title" else title

private fun perform(window: Frame, action: WindowAction) {
  when (action) {
    WindowAction.MINIMIZE -> window.extendedState = window.extendedState or Frame.ICONIFIED
    WindowAction.ZOOM -> window.extendedState = window.extendedState xor Frame.MAXIMIZED_BOTH
    WindowAction.BRING_ALL_TO_FRONT -> WindowsMenu.bringAllToFront()
  }
}
