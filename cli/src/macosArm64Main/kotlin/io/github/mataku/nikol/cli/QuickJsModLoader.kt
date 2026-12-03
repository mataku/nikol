package io.github.mataku.nikol.cli

import com.dokar.quickjs.ModuleContent
import com.dokar.quickjs.ModuleImportType
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.moduleLoader
import io.github.mataku.nikol.mod.MOD_BOOTSTRAP
import io.github.mataku.nikol.mod.MOD_HOST_FUNCTIONS
import io.github.mataku.nikol.mod.MOD_HOST_GLOBAL
import io.github.mataku.nikol.mod.MOD_JS_STACK_BYTES
import io.github.mataku.nikol.mod.MOD_MAIN_NAME
import io.github.mataku.nikol.mod.ModLimits
import io.github.mataku.nikol.mod.ModLoader
import io.github.mataku.nikol.mod.NIKOL_EXPORTS
import io.github.mataku.nikol.mod.NIKOL_MODULE
import io.github.mataku.nikol.mod.isRefusedModule
import io.github.mataku.nikol.mod.modModuleName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

// quickjs-kt puts the Kotlin/Native stack of a module that failed to load into the message, which says nothing about the mod.
private const val AWAIT_SLACK_MILLIS = 100L

// Cut before the lines and spaces are worked on: a mod can throw a string as large as its memory limit.
private const val MAX_MESSAGE_CHARS = 2_000

private val NATIVE_FRAME = Regex("""\d+\s+\S+\s+0x[0-9a-f]+\s.*""")

private fun withoutNativeFrames(message: String): String =
  message.lineSequence().takeWhile { !NATIVE_FRAME.matches(it.trim()) }.joinToString("\n").trim()

/**
 * Loads a mod's main file in QuickJS as nikol does, with the same bootstrap, imports and limits, and checks that it called `nikol.register`.
 * The host functions do nothing and return null, so that a mod's top-level code reads no file and starts no program; only `home` answers, as it reads nothing.
 */
class QuickJsModLoader(private val limits: ModLimits = ModLimits(), private val home: String) : ModLoader {
  override fun problem(source: String, imported: (String) -> String?): String? = runBlocking {
    val loader = moduleLoader {
      normalize { baseName, requested -> modModuleName(baseName, requested) }
      load { name, type ->
        when {
          type != ModuleImportType.Js -> null
          name == NIKOL_MODULE -> ModuleContent.Source(NIKOL_EXPORTS)
          isRefusedModule(name) -> null
          else -> imported(name)?.let(ModuleContent::Source)
        }
      }
    }
    val quickJs = QuickJs.create(Dispatchers.Default, loader)
    try {
      quickJs.memoryLimit = limits.memoryBytes
      quickJs.maxStackSize = MOD_JS_STACK_BYTES
      quickJs.evaluationTimeoutMillis = limits.loadMillis
      quickJs.define(MOD_HOST_GLOBAL) {
        MOD_HOST_FUNCTIONS.forEach { name -> function(name) { if (name == "home") home else null } }
      }
      // The engine's timeout is checked only while JavaScript runs, so a top-level await that never settles would wait forever without this.
      val registered = withTimeout(limits.loadMillis + AWAIT_SLACK_MILLIS) {
        quickJs.evaluate<Any?>(MOD_BOOTSTRAP, filename = "nikol-bootstrap.js")
        quickJs.evaluate<Any?>(source, filename = MOD_MAIN_NAME, asModule = true)
        // Compared in JavaScript and read as Any?: the mod can replace __registered, and quickjs-kt hands a JavaScript null to a Boolean unchecked.
        quickJs.evaluate<Any?>("nikol.__registered() === true")
      }
      if (registered == true) null else "loads but does not call nikol.register"
    } catch (e: TimeoutCancellationException) {
      "took longer than ${limits.loadMillis} ms to load, so nikol would stop it"
    } catch (e: QuickJsInterruptedException) {
      "took longer than ${limits.loadMillis} ms to load, so nikol would stop it"
    } catch (e: QuickJsException) {
      "does not load: ${withoutNativeFrames((e.message ?: e.toString()).take(MAX_MESSAGE_CHARS))}"
    } finally {
      quickJs.close()
    }
  }
}
