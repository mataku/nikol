package io.github.mataku.nikol.cli

// Nikol runs on macOS only, so on Linux there is no socket to look for: saying so beats "is Nikol running?" from a failed connect.
internal actual fun connectToNikol(home: String): Int = throw CliException("the agent commands need Nikol, which runs on macOS only; on Linux, nikol checks a config folder with \"lens lint\" and \"settings lint\"")
