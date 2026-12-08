package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry

// At most one word between the verb and "again", so that "click Delete again" is caught while "run the same command again" is not.
private val CLICK_AGAIN = Regex("""(?i)\b(click|press|tap)(\s+\S+)?\s+again\b""")

/** Reports text that asks for a second click to confirm, as a button whose label changes on the first; macOS asks with an alert. */
class ClickTwiceConfirmation(config: Config) : Rule(config, "Confirm with Alert instead of asking for a second click.") {
  override fun visitLiteralStringTemplateEntry(entry: KtLiteralStringTemplateEntry) {
    super.visitLiteralStringTemplateEntry(entry)
    val found = CLICK_AGAIN.find(entry.text) ?: return
    report(Finding(Entity.from(entry), "`${found.value}` confirms with a second click: ask with Alert in ui/core/mac instead, as macOS does."))
  }
}
