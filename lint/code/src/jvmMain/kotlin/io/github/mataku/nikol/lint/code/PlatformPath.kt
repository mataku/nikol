package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry

// The pattern names the folders it looks for, which is not a use of them.
@Suppress("PlatformPath")
private val MAC_FOLDER = Regex("""/Applications|Application Support|(^|/)Library(/|$)""")

// Kept apart from PlatformApi so that a use of one that must stay is suppressed by its own name.
class PlatformPath(config: Config) : Rule(config, "Take macOS folders from the platform code instead of writing them.") {
  override fun visitLiteralStringTemplateEntry(entry: KtLiteralStringTemplateEntry) {
    super.visitLiteralStringTemplateEntry(entry)
    val folder = MAC_FOLDER.find(entry.text) ?: return
    report(Finding(Entity.from(entry), "`${folder.value.trim('/')}` is a macOS folder: take it from the platform code instead."))
  }
}
