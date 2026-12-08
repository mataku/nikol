package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.runtime.Composable

/** Opens a link a lens drew, after asking the user. */
internal expect fun openLensLink(url: String)

/** [content] with a menu of [items], label and action, that opens on a secondary click; [items] is read only when the menu opens. */
@Composable
internal expect fun LensMenuArea(items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit)
