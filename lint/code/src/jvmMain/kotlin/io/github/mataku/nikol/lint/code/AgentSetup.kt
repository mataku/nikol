package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry

// The pattern names what it looks for, which is not a use of it.
@Suppress("AgentSetup")
private val SETUP = Regex(
  listOf(
    """(?<![\w.])\.(claude|codex)(?![\w.-])""",
    """(?<![\w.])\.claude\.json\b""",
    """\b(CLAUDE|AGENTS)(\.local|\.override)?\.md\b""",
    """\b(CLAUDE|ANTHROPIC|CODEX|OPENAI)_[A-Z][A-Z_]*""",
    """(?<!\w)\.(zshrc|zshenv|zprofile|zlogin|zlogout|bashrc|bash_profile|bash_login|profile)\b""",
    """\bZDOTDIR\b""",
    """\bconfig\.fish\b|\bfish/conf\.d\b""",
  ).joinToString("|"),
)

/**
 * Reports a string that names a coding agent's own files or variables, or a shell's startup file. Nikol leaves them as the user set them up
 * (AGENTS.md, Using the user's agents and files), so the few places that read one or set the one variable are named, each with its reason.
 * It reports the name and not the write, since what is done with a path is not told by how it is written.
 */
class AgentSetup(config: Config) : Rule(config, "Leave the user's agents and shells as the user set them up.") {
  override fun visitLiteralStringTemplateEntry(entry: KtLiteralStringTemplateEntry) {
    super.visitLiteralStringTemplateEntry(entry)
    val found = SETUP.find(entry.text) ?: return
    report(
      Finding(
        Entity.from(entry),
        "`${found.value}` is the user's own setup, which Nikol never changes: show the user the steps instead. " +
          "Where it is only read or shown, keep it with @Suppress(\"AgentSetup\") and the reason.",
      ),
    )
  }
}
