package io.github.mataku.nikol.ui

import io.github.mataku.nikol.control.Presence
import io.github.mataku.nikol.control.RoleEntry
import io.github.mataku.nikol.control.RoleTemplates
import io.github.mataku.nikol.control.SetCopy
import io.github.mataku.nikol.control.TemplateFile
import io.github.mataku.nikol.delegation.RoleFields
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoleListTest {
  private val uiThread = Executors.newSingleThreadExecutor()
  private val ui = uiThread.asCoroutineDispatcher()
  private val scope = CoroutineScope(SupervisorJob() + ui)

  @AfterTest
  fun cleanUp() {
    scope.cancel()
    uiThread.shutdownNow()
  }

  private class SlowCopy : RoleEditor {
    val copying = CountDownLatch(1)
    val finishCopy = CountDownLatch(1)
    val finishSecondRead = CountDownLatch(1)
    val copied = ArrayList<String>()

    override fun entries() = emptyList<RoleEntry>()

    override fun save(name: String, change: (RoleFields) -> RoleFields): String? = null

    override fun create(name: String): String? = null

    override fun delete(name: String): String? = null

    override fun reveal(name: String): String? = null

    override fun showTemplates(): String? = null

    override fun templateFiles(set: String): List<TemplateFile> {
      if (set != RoleTemplates.SETS.first()) finishSecondRead.await(5, TimeUnit.SECONDS)
      return RoleTemplates.NAMES.map { TemplateFile(it, null, Presence.MISSING) }
    }

    override fun copySet(set: String): SetCopy {
      copied += set
      copying.countDown()
      finishCopy.await(5, TimeUnit.SECONDS)
      return SetCopy(RoleTemplates.NAMES, emptyList(), null)
    }
  }

  @Test
  fun choosingASetWhileTheCopyRunsNeitherReopensTheSheetNorChangesWhatIsCopied() = runBlocking {
    val editor = SlowCopy()
    val roles = withContext(ui) { RoleList(editor, scope, Dispatchers.IO) }
    withContext(ui) { roles.openTemplateSet() }
    withTimeout(5_000) { roles.templateSet.first { it != null } }
    withContext(ui) { roles.addTemplateSet() }
    editor.copying.await(5, TimeUnit.SECONDS)
    withContext(ui) { roles.chooseTemplateSet("claude-and-codex") }
    editor.finishCopy.countDown()
    withTimeout(5_000) { roles.templateSet.first { it == null } }
    editor.finishSecondRead.countDown()
    Thread.sleep(200)
    withContext(ui) { assertNull(roles.templateSet.value) }
    assertEquals(listOf("any-agent"), editor.copied)
  }
}
