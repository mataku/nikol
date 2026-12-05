package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable

// Not window.open: a page that shows mods only demonstrates them, and a link a mod draws is not the page's to follow.
internal actual fun openModLink(url: String) = println("open link $url")

// Not ContextMenuArea, which only the desktop toolkit has; the browser draws the button without its menu.
@Composable
internal actual fun ModMenuArea(items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit) {
  content()
}
