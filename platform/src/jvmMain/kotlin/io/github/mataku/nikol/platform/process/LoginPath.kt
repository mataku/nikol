package io.github.mataku.nikol.platform.process

import java.io.IOException
import java.util.concurrent.TimeUnit

private val USUAL_FOLDERS = listOf("/opt/homebrew/bin", "/usr/local/bin")

// Not the inherited PATH: an app opened from the Dock gets launchd's `/usr/bin:/bin:/usr/sbin:/sbin`, where Homebrew's or Docker's programs are not found.
// Not `echo $PATH`: fish prints its PATH as a list joined by spaces, where `printenv` prints it the same way from every shell.
fun loginPath(shell: String, inherited: String, timeoutMillis: Long = 5_000, onFallback: (String) -> Unit = {}): String {
  val read = try {
    val process = ProcessBuilder(shell, "-l", "-c", "/usr/bin/printenv PATH")
      .redirectInput(ProcessBuilder.Redirect.from(java.io.File("/dev/null")))
      .redirectError(ProcessBuilder.Redirect.DISCARD)
      .start()
    val output = StringBuilder()
    val reader = Thread { output.append(process.inputReader().readText()) }.apply { isDaemon = true; start() }
    if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
      process.descendants().forEach { it.destroyForcibly() }
      process.destroyForcibly()
      null
    } else {
      reader.join(timeoutMillis)
      // A login script may print a greeting first; PATH is the last line.
      synchronized(output) { output.toString() }.lines().lastOrNull { it.isNotBlank() }?.trim()?.takeIf { process.exitValue() == 0 && it.startsWith("/") }
    }
  } catch (e: IOException) {
    null
  }
  if (read != null) return read
  onFallback("could not read PATH from $shell; using the inherited one with ${USUAL_FOLDERS.joinToString()}")
  return (inherited.split(':').filter { it.isNotEmpty() } + USUAL_FOLDERS).distinct().joinToString(":")
}
