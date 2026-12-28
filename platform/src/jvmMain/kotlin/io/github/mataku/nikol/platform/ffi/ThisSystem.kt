package io.github.mataku.nikol.platform.ffi

/**
 * The implementation of [what] for the system Nikol runs on.
 * Linux on x86-64 only: the flags of `open` and the layout of `struct epoll_event` differ on its other processors, and a wrong `O_NOFOLLOW` would follow a link without a word.
 */
internal fun <T> forThisSystem(what: String, mac: () -> T, linux: () -> T): T {
  val os = System.getProperty("os.name").orEmpty()
  val processor = System.getProperty("os.arch").orEmpty()
  return when {
    os.startsWith("Mac") -> mac()
    os == "Linux" && processor == "amd64" -> linux()
    else -> error("Nikol has no $what support for $os on $processor")
  }
}
