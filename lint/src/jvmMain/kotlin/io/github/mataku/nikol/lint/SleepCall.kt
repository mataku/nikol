package io.github.mataku.nikol.lint

import dev.detekt.api.Config

/**
 * Reports a sleep, such as `Thread.sleep`, in code whose lint resolves types: the JVM code of the app and its modules, and their tests.
 * A sleep that waits for something is polling, which wakes for nothing and adds its interval to every answer; wait for the event instead.
 * A poll that must stay, because nothing reports the event, takes `@Suppress("SleepCall")` with the missing event and the interval's reason beside it.
 */
class SleepCall(config: Config) : ForbiddenReferences(config, "Wait for the event rather than sleeping and checking again.")
