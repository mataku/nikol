package io.github.mataku.nikol.settings.core

/** The folder for settings.json and lenses: `$XDG_CONFIG_HOME/nikol`, else `~/.config/nikol`. */
fun configDirectory(xdgConfigHome: String?, home: String): String {
  val base = xdgConfigHome?.takeIf { it.startsWith("/") }?.trimEnd('/') ?: "${home.trimEnd('/')}/.config"
  return "$base/nikol"
}
