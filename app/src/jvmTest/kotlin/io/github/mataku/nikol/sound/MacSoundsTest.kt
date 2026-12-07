package io.github.mataku.nikol.sound

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacSoundsTest {
  private val userFolder: Path = Files.createTempDirectory("nikol-sounds")
  private val sounds = MacSounds(userFolder)

  @Test
  fun listsTheSystemSoundsByName() {
    assertTrue("Glass" in sounds.choices().system, sounds.choices().system.toString())
  }

  @Test
  fun listsUserSoundsWithAPlayableExtension() {
    userFolder.resolve("chime.mp3").writeText("")
    userFolder.resolve("bell.m4a").writeText("")
    userFolder.resolve("notes.txt").writeText("")
    userFolder.resolve("folder.wav").createDirectories()
    assertEquals(listOf("bell.m4a", "chime.mp3"), sounds.choices().user)
  }

  @Test
  fun aMissingUserFolderListsNothing() {
    assertEquals(emptyList(), MacSounds(userFolder.resolve("missing")).choices().user)
  }

  @Test
  fun findsTheFileOfASystemSound() {
    assertEquals(Path.of("/System/Library/Sounds/Glass.aiff"), sounds.fileOf(SoundRef.System("Glass")))
    assertNull(sounds.fileOf(SoundRef.System("NoSuchSound")))
  }

  @Test
  fun eachBuiltinSoundIsAFileAppKitCanRead() {
    BUILTIN_SOUNDS.forEach { name ->
      val file = sounds.fileOf(SoundRef.Builtin(name))
      assertTrue(file != null && AppKitSounds.canRead(file), name)
    }
    assertNull(sounds.fileOf(SoundRef.Builtin("chime")))
  }

  @Test
  fun aUserSoundIsFoundOnlyInsideTheUserFolder() {
    userFolder.resolve("chime.mp3").writeText("")
    assertEquals(userFolder.resolve("chime.mp3"), sounds.fileOf(SoundRef.User("chime.mp3")))
    assertNull(sounds.fileOf(SoundRef.User("../chime.mp3")))
    assertNull(sounds.fileOf(SoundRef.User("missing.mp3")))
  }

  @Test
  fun appKitReadsASystemSoundAndRefusesAFileThatIsNotSound() {
    assertTrue(AppKitSounds.canRead(Path.of("/System/Library/Sounds/Glass.aiff")))
    val text = userFolder.resolve("fake.mp3").apply { writeText("not a sound") }
    assertFalse(AppKitSounds.canRead(text))
  }

  @Test
  fun workSentToTheMainQueueRuns() {
    val ran = CountDownLatch(1)
    AppKitSounds.onMainQueue { ran.countDown() }
    assertTrue(ran.await(5, TimeUnit.SECONDS), "the main queue never ran the work")
  }

  @Test
  fun aFailureOnTheMainQueueDoesNotStopLaterWork() {
    val ran = CountDownLatch(1)
    AppKitSounds.onMainQueue { error("boom") }
    AppKitSounds.onMainQueue { ran.countDown() }
    assertTrue(ran.await(5, TimeUnit.SECONDS))
  }

  @Test
  fun aSystemSoundStartsPlayingOnTheMainQueue() {
    val ran = CountDownLatch(1)
    var started = false
    AppKitSounds.onMainQueue {
      started = AppKitSounds.startsSilently(Path.of("/System/Library/Sounds/Glass.aiff"))
      ran.countDown()
    }
    assertTrue(ran.await(5, TimeUnit.SECONDS), "the main queue did not run the block")
    assertTrue(started, "NSSound did not start the sound")
  }

  @Test
  fun playLeavesFindingTheFileToTheLookupThread() {
    val queued = mutableListOf<Runnable>()
    val folder = userFolder.resolve("missing")
    MacSounds(folder) { queued += it }.play(SoundRef.User("chime.mp3"))
    assertEquals(1, queued.size)
    queued.single().run()
  }
}
