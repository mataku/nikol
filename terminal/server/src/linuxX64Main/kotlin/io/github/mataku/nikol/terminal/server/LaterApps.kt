package io.github.mataku.nikol.terminal.server

/**
 * Linux has no call that tells whether a peer is sandboxed, so there the server listens for no app after the one that started it, and keeps no program for one.
 * Only tests run there. Telling by `no_new_privs`, seccomp filters and namespaces was left out: it misses a program of root's that entered a Landlock domain.
 */
internal const val TAKES_LATER_APPS = false
