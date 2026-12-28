package io.github.mataku.nikol.lens.runtime

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.nio.file.Path

private const val LANDLOCK_CREATE_RULESET = 444
private const val SECCOMP = 317

/**
 * Commands that run their last arguments where the lens server may not enter its sandbox, which stands in for a system that refuses it.
 * On macOS a process already in a sandbox may not enter another; Linux allows that, so there a seccomp filter refuses a call the sandbox needs, once for each of its halves.
 */
@Suppress("PlatformApi") // The tests' own choice by OS, of which nothing reaches the app.
val WITHOUT_A_SANDBOX: List<List<String>> =
  if (System.getProperty("os.name").startsWith("Mac")) {
    listOf(listOf("/usr/bin/sandbox-exec", "-p", "(version 1)(allow default)"))
  } else {
    listOf(LANDLOCK_CREATE_RULESET, SECCOMP).map { call ->
      listOf(
        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "--enable-native-access=ALL-UNNAMED",
        "-cp",
        System.getProperty("java.class.path"),
        WithoutACall::class.java.name,
        call.toString(),
      )
    }
  }

/** Becomes the program its arguments after the first name, in the same process, once the kernel refuses it the system call of the number the first one gives. */
object WithoutACall {
  private const val PR_SET_SECCOMP = 22
  private const val PR_SET_NO_NEW_PRIVS = 38
  private const val SECCOMP_MODE_FILTER = 2L

  private const val LOAD_WORD = 0x20
  private const val JUMP_IF_EQUAL = 0x15
  private const val RETURN = 0x06
  private const val ALLOW = 0x7fff0000
  private const val REFUSE_WITH_EPERM = 0x00050001

  private val linker = Linker.nativeLinker()

  private fun function(name: String, descriptor: FunctionDescriptor, vararg options: Linker.Option) =
    linker.downcallHandle(linker.defaultLookup().find(name).orElseThrow(), descriptor, *options)

  @JvmStatic
  fun main(args: Array<String>) {
    val arena = Arena.global()
    val prctl = function(
      "prctl",
      FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG),
      Linker.Option.firstVariadicArg(1),
    )
    check(prctl.invoke(PR_SET_NO_NEW_PRIVS, 1L, 0L, 0L, 0L) as Int == 0)

    // Each instruction is a code (2 bytes), the jumps when true and when false (1 byte each) and a value. The call's number comes first in what the filter reads.
    val instructions = listOf(
      Triple(LOAD_WORD, 0, 0),
      Triple(JUMP_IF_EQUAL, 1 shl 8, args.first().toInt()),
      Triple(RETURN, 0, REFUSE_WITH_EPERM),
      Triple(RETURN, 0, ALLOW),
    )
    val filter = arena.allocate(8L * instructions.size, 8)
    instructions.forEachIndexed { index, (code, jumps, value) ->
      filter.set(JAVA_SHORT, 8L * index, code.toShort())
      filter.set(JAVA_SHORT, 8L * index + 2, jumps.toShort())
      filter.set(JAVA_INT, 8L * index + 4, value)
    }
    val program = arena.allocate(MemoryLayout.structLayout(JAVA_SHORT, MemoryLayout.paddingLayout(6), ADDRESS))
    program.set(JAVA_SHORT, 0, instructions.size.toShort())
    program.set(ADDRESS, 8, filter)
    check(prctl.invoke(PR_SET_SECCOMP, SECCOMP_MODE_FILTER, program.address(), 0L, 0L) as Int == 0)

    val command = args.drop(1)
    val argv = arena.allocate(ADDRESS, command.size + 1L)
    command.forEachIndexed { index, argument -> argv.setAtIndex(ADDRESS, index.toLong(), arena.allocateFrom(argument)) }
    argv.setAtIndex(ADDRESS, command.size.toLong(), MemorySegment.NULL)
    function("execv", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)).invoke(argv.getAtIndex(ADDRESS, 0), argv) as Int
    error("${command.first()} did not start")
  }
}
