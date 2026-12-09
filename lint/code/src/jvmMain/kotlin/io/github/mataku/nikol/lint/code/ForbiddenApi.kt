package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config

/**
 * Reports the toolkit's ready-made components outside ui/core/mac, where Nikol's own are: Material, the toolkit's popups, dialogs
 * and click handling, Swing, and what opens a link without asking. How a use is found is in [ForbiddenReferences].
 */
class ForbiddenApi(config: Config) : ForbiddenReferences(config, "Use Nikol's own component for this instead of the toolkit's.")
