package io.github.mataku.nikol.ui.core.menu

import io.github.mataku.nikol.settings.core.input.KeyChord

/**
 * The menus of the screen's menu bar beside the app menu.
 * An item carries a value [A] of the caller's choosing rather than a callback, so that two models compare by what they show and run.
 */
data class MenuBarModel<out A>(val menus: List<AppMenu<A>>)

data class AppMenu<out A>(val title: String, val entries: List<MenuEntry<A>>)

sealed interface MenuEntry<out A> {
  data class Item<out A>(val title: String, val action: A, val shortcut: KeyChord?) : MenuEntry<A>

  data class WindowItem(val title: String, val action: WindowAction, val shortcut: KeyChord?) : MenuEntry<Nothing>

  data object Separator : MenuEntry<Nothing>
}

/** What the system does to windows, which the menu bar runs itself rather than through the caller. */
enum class WindowAction { MINIMIZE, ZOOM, BRING_ALL_TO_FRONT }
