package io.github.mataku.nikol.app.sound

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.settings.core.sound.Sounds
import io.github.mataku.nikol.settings.core.sound.isPlainFileName
import io.github.mataku.nikol.settings.core.sound.soundChoices
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

private val MAC_EXTENSIONS = setOf("mp3", "m4a", "wav", "aiff", "aif", "caf")

// The newer alert tones in System Settings live in ToneLibrary.framework, a private framework whose layout can change with any macOS update.
private val MAC_SYSTEM_FOLDERS = listOf(
  Path.of("/System/Library/Sounds"),
  Path.of("/Library/Sounds"),
  Path.of(System.getProperty("user.home"), "Library", "Sounds"),
)

// Finding a sound lists folders, so that it does not happen on the thread that called play, usually the UI's.
private val SOUND_LOOKUPS: Executor = Executors.newSingleThreadExecutor { Thread(it, "nikol-sound-lookup").apply { isDaemon = true } }

internal class MacSounds(private val userFolder: Path, private val lookups: Executor = SOUND_LOOKUPS) : Sounds {
  override fun choices(): SoundChoices = soundChoices(MAC_SYSTEM_FOLDERS.flatMap(::fileNames), fileNames(userFolder), MAC_EXTENSIONS)

  override fun play(sound: SoundRef) {
    lookups.execute { fileOf(sound)?.let(AppKitSounds::play) }
  }

  fun fileOf(sound: SoundRef): Path? = when (sound) {
    is SoundRef.System -> MAC_SYSTEM_FOLDERS.firstNotNullOfOrNull { folder ->
      fileNames(folder).firstOrNull { it.substringBeforeLast('.') == sound.name && it.substringAfterLast('.').lowercase() in MAC_EXTENSIONS }
        ?.let(folder::resolve)
    }
    is SoundRef.Builtin -> BuiltinSoundFiles.fileOf(sound.name)
    is SoundRef.User -> sound.name.takeIf(::isPlainFileName)?.let(userFolder::resolve)?.takeIf { it.isRegularFile() }
  }

  private fun fileNames(folder: Path): List<String> =
    if (!folder.isDirectory()) emptyList() else runCatching { folder.listDirectoryEntries().filter { it.isRegularFile() }.map { it.name } }.getOrDefault(emptyList())
}

internal object AppKitSounds {
  private val arena = Arena.global()
  private val objc = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", arena)

  // Loaded here as well as by AWT, so that NSSound is found in a process without a window, such as the tests.
  @Suppress("unused")
  private val appKit = SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", arena)

  private val getClass = objc.function("objc_getClass", ADDRESS, ADDRESS)
  private val selector = objc.function("sel_registerName", ADDRESS, ADDRESS)
  private val msgSend = objc.find("objc_msgSend").orElseThrow()
  private val send = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
  private val sendPointer = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS))
  private val sendPointerFlag = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_BOOLEAN))
  private val sendForFlag = linker.downcallHandle(msgSend, FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS))
  private val sendFloat = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_FLOAT))

  private val dispatchAsync = linker.defaultLookup().function("dispatch_async_f", null, ADDRESS, ADDRESS, ADDRESS)
  private val mainQueue = linker.defaultLookup().find("_dispatch_main_q").orElseThrow()
  private val pending = ConcurrentLinkedQueue<() -> Unit>()
  private val drainStub = linker.upcallStub(
    MethodHandles.lookup().findStatic(AppKitSounds::class.java, "drain", MethodType.methodType(Void.TYPE, MemorySegment::class.java)),
    FunctionDescriptor.ofVoid(ADDRESS),
    arena,
  )

  // Touched only on the main queue. Kept rather than released after play, which could free a sound before it finishes.
  private val loaded = HashMap<Path, MemorySegment>()

  fun play(file: Path) = onMainQueue {
    val sound = loaded.getOrPut(file) { load(file) }
    if (sound == MemorySegment.NULL || !start(sound)) {
      loaded.remove(file)
      System.err.println("nikol: could not play $file")
    }
  }

  fun onMainQueue(block: () -> Unit) {
    pending += block
    dispatchAsync.invokeExact(mainQueue, MemorySegment.NULL, drainStub) as Unit
  }

  fun startsSilently(file: Path): Boolean {
    val sound = load(file)
    if (sound == MemorySegment.NULL) return false
    sendFloat.invokeExact(sound, sel("setVolume:"), 0f) as Unit
    val started = start(sound)
    send.invokeExact(sound, sel("stop")) as MemorySegment
    send.invokeExact(sound, sel("release")) as MemorySegment
    return started
  }

  private fun start(sound: MemorySegment): Boolean {
    send.invokeExact(sound, sel("stop")) as MemorySegment
    return sendForFlag.invokeExact(sound, sel("play")) as Boolean
  }

  fun canRead(file: Path): Boolean {
    val sound = load(file)
    if (sound == MemorySegment.NULL) return false
    send.invokeExact(sound, sel("release")) as MemorySegment
    return true
  }

  // An exception thrown out of an upcall ends the JVM, so nothing may leave here.
  @JvmStatic
  private fun drain(@Suppress("UNUSED_PARAMETER") context: MemorySegment) {
    while (true) {
      val next = pending.poll() ?: return
      try {
        next()
      } catch (e: Throwable) {
        System.err.println("nikol: playing a sound failed: $e")
      }
    }
  }

  private fun load(file: Path): MemorySegment {
    if (!Files.isReadable(file)) return MemorySegment.NULL
    Arena.ofConfined().use { local ->
      val nsString = send.invokeExact(cls("NSString"), sel("alloc")) as MemorySegment
      val path = sendPointer.invokeExact(nsString, sel("initWithUTF8String:"), local.allocateFrom(file.toAbsolutePath().toString())) as MemorySegment
      try {
        val nsSound = send.invokeExact(cls("NSSound"), sel("alloc")) as MemorySegment
        return sendPointerFlag.invokeExact(nsSound, sel("initWithContentsOfFile:byReference:"), path, true) as MemorySegment
      } finally {
        send.invokeExact(path, sel("release")) as MemorySegment
      }
    }
  }

  private fun cls(name: String): MemorySegment = Arena.ofConfined().use { getClass.invokeExact(it.allocateFrom(name)) as MemorySegment }

  private fun sel(name: String): MemorySegment = Arena.ofConfined().use { selector.invokeExact(it.allocateFrom(name)) as MemorySegment }
}
