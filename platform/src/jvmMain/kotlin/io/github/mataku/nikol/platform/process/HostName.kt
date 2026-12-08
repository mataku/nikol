package io.github.mataku.nikol.platform.process

import java.lang.foreign.Arena

private const val HOST_NAME_BUFFER = 256L

// Not InetAddress.getLocalHost(): it may wait on a DNS lookup, and this runs while the app starts.
fun localHostName(): String = Arena.ofConfined().use { arena ->
  val name = arena.allocate(HOST_NAME_BUFFER)
  if (Libc.gethostname.invoke(name, HOST_NAME_BUFFER) as Int != 0) "" else name.getString(0)
}
