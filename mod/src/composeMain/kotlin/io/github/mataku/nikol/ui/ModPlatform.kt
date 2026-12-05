package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable

/** Opens a link a mod drew, after asking the user. */
internal expect fun openModLink(url: String)

/** [content] with a menu of [items], label and action, that opens on a secondary click; [items] is read only when the menu opens. */
@Composable
internal expect fun ModMenuArea(items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit)
