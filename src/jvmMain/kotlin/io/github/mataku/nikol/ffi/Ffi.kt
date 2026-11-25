package io.github.mataku.nikol.ffi

import java.io.File
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.SymbolLookup
import java.lang.invoke.MethodHandle

internal val linker: Linker = Linker.nativeLinker()

internal fun descriptor(result: MemoryLayout?, args: Array<out MemoryLayout>): FunctionDescriptor =
  if (result == null) FunctionDescriptor.ofVoid(*args) else FunctionDescriptor.of(result, *args)

internal fun SymbolLookup.function(
  name: String,
  result: MemoryLayout?,
  vararg args: MemoryLayout,
  variadicFrom: Int? = null,
): MethodHandle {
  val options = variadicFrom?.let { arrayOf(Linker.Option.firstVariadicArg(it)) } ?: emptyArray()
  return linker.downcallHandle(find(name).orElseThrow { IllegalStateException("$name not found") }, descriptor(result, args), *options)
}

internal fun nativeFile(name: String): File {
  val directory = checkNotNull(System.getProperty("nikol.native")) { "the nikol.native system property is not set" }
  val file = File(directory, name)
  check(file.isFile) { "$file is missing; run scripts/build-native.sh" }
  return file
}

internal fun checkOk(result: Int, what: String) = check(result == 0) { "$what failed: $result" }
