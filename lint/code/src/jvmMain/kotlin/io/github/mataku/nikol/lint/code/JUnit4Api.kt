package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config

/**
 * Reports JUnit 4, which some modules' tests can still import, since the Compose UI test library and Roborazzi bring it: the tests run on
 * JUnit Jupiter, which leaves out a test marked with JUnit 4's `@Test` without a word. How a use is found is in [ForbiddenReferences].
 */
class JUnit4Api(config: Config) : ForbiddenReferences(config, "Use kotlin.test or JUnit Jupiter instead of JUnit 4, whose tests do not run.")
