package io.github.mataku.nikol.platform.ffi

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.invoke.MethodHandle

val linker: Linker = Linker.nativeLinker()

fun descriptor(result: MemoryLayout?, args: Array<out MemoryLayout>): FunctionDescriptor =
  if (result == null) FunctionDescriptor.ofVoid(*args) else FunctionDescriptor.of(result, *args)

fun SymbolLookup.function(
  name: String,
  result: MemoryLayout?,
  vararg args: MemoryLayout,
  variadicFrom: Int? = null,
  capturesErrno: Boolean = false,
): MethodHandle {
  val options = listOfNotNull(variadicFrom?.let { Linker.Option.firstVariadicArg(it) }, if (capturesErrno) Linker.Option.captureCallState(ERRNO) else null).toTypedArray()
  return linker.downcallHandle(find(name).orElseThrow { IllegalStateException("$name not found") }, descriptor(result, args), *options)
}

private const val ERRNO = "errno"
private val errnoHandle = Linker.Option.captureStateLayout().varHandle(MemoryLayout.PathElement.groupElement(ERRNO))

/** Room for the error of a call to a function made with `capturesErrno`, which takes it as its first argument. */
fun Arena.errnoState(): MemorySegment = allocate(Linker.Option.captureStateLayout())

/** The error the call that was given this state left. Read from the state rather than from `errno` itself, which the JVM's own calls may have set since. */
fun MemorySegment.errno(): Int = errnoHandle.get(this, 0L) as Int

fun checkOk(result: Int, what: String) = check(result == 0) { "$what failed: $result" }
