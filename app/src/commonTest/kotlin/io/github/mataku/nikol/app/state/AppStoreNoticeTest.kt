package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.notice.MAX_NOTICES
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.NoticeSetting
import io.github.mataku.nikol.settings.core.NoticeSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppStoreNoticeTest {
  private val host = FakeHost()
  private val sounds = FakeSounds()
  private val saved = ArrayList<Settings>()
  private var now = 0L
  private val posted = ArrayList<() -> Unit>()
  private var store = storeWith(Settings())
  private val state get() = store.state.value

  private fun storeWith(settings: Settings) =
    AppStore(host, FakeClipboard(), LoadedSettings(settings, SettingsLoad.OK), { saved += it }, sounds = sounds, clock = { now }) { posted += it }

  private fun create(): TerminalId {
    store.run(Command.CreateWorkspace())
    return state.active!!
  }

  private fun createTab(): TerminalId {
    store.run(Command.CreateTab())
    return state.active!!
  }

  private fun report(id: TerminalId, state: State, record: String = "") {
    host.listeners.getValue(id)(TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, record, "claude-code", "", "")))
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun startWorker(caller: TerminalId): TerminalId {
    store.run(Command.StartRun(RunId(1), caller, "claude", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh"))
    return state.runs.getValue(RunId(1)).terminal
  }

  private fun tabOf(terminal: TerminalId) = state.workspaces.flatMap { it.tabs }.single { it.terminal == terminal }.id

  @Test
  fun anAgentThatFinishesShowsANoticeAndPlaysItsSound() {
    val id = create()
    createTab()
    report(id, State.WORKING)
    report(id, State.DONE)
    val notice = state.notices.single()
    assertEquals(NoticeKind.DONE, notice.kind)
    assertEquals(tabOf(id), notice.tab)
    assertEquals("Claude Code", notice.agent)
    assertEquals(state.workspaceName(state.workspaces.single()), notice.workspace)
    assertEquals(listOf<SoundRef>(SoundRef.Builtin("done")), sounds.played)
  }

  @Test
  fun errorAndBlockedPlayTheirOwnSounds() {
    val id = create()
    report(id, State.ERROR)
    report(id, State.BLOCKED)
    assertEquals(listOf(NoticeKind.ERROR, NoticeKind.BLOCKED), state.notices.map { it.kind })
    assertEquals(listOf<SoundRef>(SoundRef.Builtin("error"), SoundRef.Builtin("blocked")), sounds.played)
  }

  @Test
  fun aStatusThatKeepsComingBackShowsEachNoticeButPlaysItsSoundOnceInAWhile() {
    val id = create()
    repeat(5) {
      report(id, State.BLOCKED)
      report(id, State.WORKING)
    }
    assertEquals(MAX_NOTICES, state.notices.size)
    assertEquals(listOf<SoundRef>(SoundRef.Builtin("blocked")), sounds.played)
    now += SOUND_GAP_MILLIS
    report(id, State.BLOCKED)
    assertEquals(2, sounds.played.size)
  }

  @Test
  fun aKindThatIsOffShowsNothingAndPlaysNothing() {
    store = storeWith(Settings(notices = NoticeSettings().with(NoticeKind.DONE, NoticeSetting(enabled = false, sound = SoundRef.System("Glass")))))
    val id = create()
    report(id, State.DONE)
    assertTrue(state.notices.isEmpty())
    assertTrue(sounds.played.isEmpty())
  }

  @Test
  fun aKindWithoutASoundShowsANoticeSilently() {
    store = storeWith(Settings(notices = NoticeSettings().with(NoticeKind.DONE, NoticeSetting(enabled = true, sound = null))))
    val id = create()
    report(id, State.DONE)
    assertEquals(1, state.notices.size)
    assertTrue(sounds.played.isEmpty())
  }

  @Test
  fun doneOnTheTabOnScreenIsSilent() {
    val id = create()
    report(id, State.DONE)
    assertEquals(1, state.notices.size)
    assertTrue(sounds.played.isEmpty())
  }

  @Test
  fun doneOnTheTabOnScreenPlaysItsSoundWhileTheWindowIsNotFocused() {
    val id = create()
    store.run(Command.WindowFocus(false))
    report(id, State.DONE)
    assertEquals(listOf<SoundRef>(SoundRef.Builtin("done")), sounds.played)
  }

  @Test
  fun aWorkerThatFinishesShowsANoticeWithoutASound() {
    val worker = startWorker(create())
    store.run(Command.WindowFocus(false))
    report(worker, State.DONE)
    assertEquals(listOf(NoticeKind.DONE), state.notices.map { it.kind })
    assertTrue(sounds.played.isEmpty())
  }

  @Test
  fun aWorkerThatFailsOrWaitsStillPlaysItsSound() {
    val worker = startWorker(create())
    report(worker, State.ERROR)
    report(worker, State.BLOCKED)
    assertEquals(listOf<SoundRef>(SoundRef.Builtin("error"), SoundRef.Builtin("blocked")), sounds.played)
  }

  @Test
  fun aWorkersDoneShowsNothingWhenItsNoticeIsOff() {
    store = storeWith(Settings(notices = NoticeSettings(workerDone = false)))
    val caller = create()
    val worker = startWorker(caller)
    report(worker, State.DONE)
    assertTrue(state.notices.isEmpty())
    store.run(Command.WindowFocus(false))
    report(caller, State.DONE)
    assertEquals(listOf(tabOf(caller)), state.notices.map { it.tab })
  }

  @Test
  fun savingWorkersHistoryIsSaved() {
    store.run(Command.SetSaveWorkerHistory(true))
    assertEquals(true, state.settings.workers.saveHistory)
    assertEquals(state.settings, saved.last())
  }

  @Test
  fun turningOffAWorkersDoneNoticeIsSaved() {
    store.run(Command.SetWorkerDoneNotice(false))
    assertEquals(false, state.settings.notices.workerDone)
    assertEquals(state.settings, saved.last())
  }

  @Test
  fun aFourthNoticePushesOutTheOldest() {
    val id = create()
    listOf("a", "b", "c", "d").forEach { report(id, State.DONE, it) }
    assertEquals(listOf("b", "c", "d"), state.notices.map { it.agent })
  }

  @Test
  fun dismissTakesANoticeAway() {
    val id = create()
    report(id, State.DONE)
    store.run(Command.DismissNotice(state.notices.single().id))
    assertTrue(state.notices.isEmpty())
  }

  @Test
  fun openGoesToTheTabAndTakesTheNoticeAway() {
    val first = create()
    createTab()
    report(first, State.DONE)
    store.run(Command.OpenNotice(state.notices.single().id))
    assertEquals(first, state.active)
    assertTrue(state.notices.isEmpty())
  }

  @Test
  fun closingATabTakesItsNoticesAway() {
    val first = create()
    val second = createTab()
    report(first, State.DONE)
    report(second, State.DONE)
    store.run(Command.CloseTab(tabOf(first)))
    store.run(Command.ConfirmCloseTab)
    assertEquals(listOf(tabOf(second)), state.notices.map { it.tab })
  }

  @Test
  fun choosingASoundSavesItAndPlaysItOnce() {
    store.run(Command.SetNoticeSound(NoticeKind.ERROR, SoundRef.User("chime.mp3")))
    assertEquals(NoticeSetting(true, SoundRef.User("chime.mp3")), state.settings.notices.error)
    assertEquals(state.settings, saved.last())
    assertEquals(listOf<SoundRef>(SoundRef.User("chime.mp3")), sounds.played)
  }

  @Test
  fun choosingNoSoundPlaysNothing() {
    store.run(Command.SetNoticeSound(NoticeKind.DONE, null))
    assertEquals(NoticeSetting(true, null), state.settings.notices.done)
    assertTrue(sounds.played.isEmpty())
  }

  @Test
  fun aKindCanBeTurnedOffAndKeepsItsSound() {
    store.run(Command.SetNotice(NoticeKind.BLOCKED, false))
    assertEquals(NoticeSetting(false, SoundRef.Builtin("blocked")), state.settings.notices.blocked)
    assertEquals(state.settings, saved.last())
  }

  @Test
  fun aLensNoticesStackUpToTheLimitAndGoWhenDismissed() {
    (1..MAX_NOTICES + 1).forEach { store.run(Command.ShowLensNotice("Inbox", "Copied $it")) }
    assertEquals((2..MAX_NOTICES + 1).map { "Copied $it" }, state.lensNotices.map { it.text })
    assertEquals(setOf("Inbox"), state.lensNotices.map { it.lens }.toSet())
    assertTrue(state.notices.isEmpty())
    val first = state.lensNotices.first().id
    store.run(Command.DismissLensNotice(first))
    assertEquals((3..MAX_NOTICES + 1).map { "Copied $it" }, state.lensNotices.map { it.text })
  }
}
