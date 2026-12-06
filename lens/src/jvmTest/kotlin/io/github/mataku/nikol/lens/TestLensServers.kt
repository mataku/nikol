package io.github.mataku.nikol.lens

/** Starts the lens server that `jvmTest` builds, as the app will: with an empty environment, but for malloc's checks. */
object TestLensServers {
  val path: String = checkNotNull(System.getProperty("nikol.lensServer")) { "nikol.lensServer is not set" }

  fun process(): Process {
    val builder = ProcessBuilder(path, "--parent", ProcessHandle.current().pid().toString()).redirectError(ProcessBuilder.Redirect.INHERIT)
    builder.environment().clear()
    // Under macOS's malloc checks, which stop the server on a heap overrun that would otherwise go unseen, such as quickjs-kt's with an object result.
    builder.environment()["MallocStackLogging"] = "1"
    return builder.start()
  }

  fun start(): LensServerClient = LensServerClient(process())
}
