package io.github.mataku.nikol.files

import java.nio.file.Path
import kotlin.io.path.Path

fun nikolSupportFolder(): Path = Path(System.getProperty("user.home"), "Library", "Application Support", "nikol")

fun nikolLogFolder(): Path = Path(System.getProperty("user.home"), "Library", "Logs", "nikol")
