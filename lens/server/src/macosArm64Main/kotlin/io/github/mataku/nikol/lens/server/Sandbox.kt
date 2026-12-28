@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.server.sandbox.nikol_enter_sandbox
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString

private const val SANDBOX_REASON_BYTES = 512

// Nothing is allowed: the server uses only the pipes it was started with, which a sandbox does not take away, and asks the app for every file.
private const val SANDBOX_PROFILE = "(version 1) (deny default)"

/** Null once the server is in its sandbox, or why it could not enter it. */
fun enterSandbox(): String? = memScoped {
  val why = allocArray<ByteVar>(SANDBOX_REASON_BYTES)
  if (nikol_enter_sandbox(SANDBOX_PROFILE, why, SANDBOX_REASON_BYTES.convert()) == 0) null else why.toKString()
}
