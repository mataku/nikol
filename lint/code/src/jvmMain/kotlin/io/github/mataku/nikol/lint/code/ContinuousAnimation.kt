package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config

/**
 * Reports an animation that runs every frame for as long as it shows, such as `rememberInfiniteTransition`.
 * Each frame rebuilds the drawing of the whole window; step what moves on a timer and change only layer properties instead.
 */
class ContinuousAnimation(config: Config) : ForbiddenReferences(config, "Step what moves on a timer rather than animating every frame.")
