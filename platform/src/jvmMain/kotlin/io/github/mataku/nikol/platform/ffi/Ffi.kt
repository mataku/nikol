package io.github.mataku.nikol.platform.ffi

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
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
): MethodHandle {
  val options = variadicFrom?.let { arrayOf(Linker.Option.firstVariadicArg(it)) } ?: emptyArray()
  return linker.downcallHandle(find(name).orElseThrow { IllegalStateException("$name not found") }, descriptor(result, args), *options)
}

fun checkOk(result: Int, what: String) = check(result == 0) { "$what failed: $result" }
