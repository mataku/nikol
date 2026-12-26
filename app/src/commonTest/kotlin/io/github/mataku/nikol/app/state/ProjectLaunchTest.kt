package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.agent.protocol.AGENT_GUIDE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProjectLaunchTest {
  private val folders = ProjectFolders("/Users/me", "/Users/me/Library/Application Support/nikol/projects/1/state", "/Users/me/Library/Application Support/nikol/projects/1/launch")
  private val project = Project(ProjectId("0123456789abcdef0123456789abcdef"), "Ruby 4.1", "Upgrade the app", "One gem at a time.", listOf("~/src/my app"))

  private fun role(agent: String? = null, model: String? = null, effort: String? = null, text: String = "Keep pull requests small.") = Role(PROJECT_ROLE, agent, model, effort, null, text)

  private fun ready(role: Role? = role(), project: Project = this.project) = assertIs<OrchestratorPlan.Ready>(projectLaunch(project, role, folders)).launch

  @Test
  fun claudeCodeStartsInTheFirstRepositoryAndMayWriteOnlyTheStateFolder() {
    val launch = ready(role(model = "opus"))
    assertEquals("sh '${folders.launch}/start.sh'\r", launch.input)
    assertEquals(
      "#!/bin/sh\ncd '/Users/me/src/my app' || exit 1\nexec 'claude' '--model' 'opus' '--append-system-prompt-file' '${folders.launch}/prompt.md' '--settings' " +
        "'{\"permissions\":{\"allow\":[\"Read(/${folders.state}/**)\",\"Write(/${folders.state}/**)\",\"Edit(/${folders.state}/**)\"]}}'\n",
      launch.files.getValue("start.sh"),
    )
  }

  @Test
  fun codexMayWriteTheStateFolderAndReadsTheSameTextFromAFile() {
    val launch = ready(role(agent = "codex"))
    assertEquals(
      "#!/bin/sh\ncd '/Users/me/src/my app' || exit 1\nexec 'codex' '--add-dir' '${folders.state}' '-c' \"developer_instructions=\$(cat '${folders.launch}/instructions.toml')\"\n",
      launch.files.getValue("start.sh"),
    )
    assertEquals(tomlString(launch.files.getValue("prompt.md")), launch.files.getValue("instructions.toml"))
  }

  @Test
  fun theOtherRepositoriesAreAddedForEitherAgent() {
    val two = project.copy(repositories = listOf("/src/app", "~/it's"))
    assertContains(ready(project = two).files.getValue("start.sh"), "'--add-dir' '/Users/me/it'\\''s'\n")
    assertContains(ready(role(agent = "codex"), two).files.getValue("start.sh"), "'--add-dir' '${folders.state}' '--add-dir' '/Users/me/it'\\''s'")
  }

  @Test
  fun thePromptHoldsTheGuideTheRoleAndTheProject() {
    val prompt = ready().files.getValue("prompt.md")
    assertTrue(prompt.startsWith(AGENT_GUIDE))
    listOf("(roles/project.md):\n\nKeep pull requests small.", "Ruby 4.1", "Upgrade the app", "One gem at a time.", "/Users/me/src/my app", "${folders.state}/now.md", "${folders.state}/log.md", "Change nothing else in the project's folder").forEach { assertContains(prompt, it) }
  }

  @Test
  fun withoutARoleTheProjectStartsClaudeCode() {
    val launch = ready(role = null)
    assertContains(launch.files.getValue("start.sh"), "exec 'claude' '--append-system-prompt-file'")
    assertFalse("(roles/" in launch.files.getValue("prompt.md"))
  }

  @Test
  fun aRoleThatCannotBePassedIsRefusedByItsOwnName() {
    assertContains(assertIs<OrchestratorPlan.Refused>(projectLaunch(project, role(model = "x\\"), folders)).reason, "roles/project.md")
    assertContains(assertIs<OrchestratorPlan.Refused>(projectLaunch(project, role(agent = "gemini"), folders)).reason, "roles/project.md names gemini")
    assertContains(assertIs<OrchestratorPlan.Refused>(projectLaunch(project, role(agent = "codex", text = "\u0001".repeat(200_000)), folders)).reason, "too long to pass to Codex")
  }

  // A "*" in the home folder's name would make the rule allow more than the state folder, and fish reads a backslash in quotes as an escape.
  @Test
  fun aFolderWhoseNameCannotBePassedSafelyIsRefused() {
    assertIs<OrchestratorPlan.Refused>(projectLaunch(project, null, folders.copy(state = "/Users/m*/state")))
    assertIs<OrchestratorPlan.Refused>(projectLaunch(project, null, folders.copy(launch = "/Users/m\\/launch")))
  }

  @Test
  fun theSettingsShowTheWordsTheLaunchUses() {
    assertEquals(
      listOf(
        "Claude Code: sh ~/p/launch/start.sh, which runs claude --model <model> --effort <effort> --append-system-prompt-file ~/p/launch/prompt.md --settings <settings that allow reading and writing ~/p/state> --add-dir <each further repository>",
        "Codex: sh ~/p/launch/start.sh, which runs codex -m <model> -c model_reasoning_effort=<effort> --add-dir ~/p/state --add-dir <each further repository> -c developer_instructions=\"\$(cat ~/p/launch/instructions.toml)\"",
      ),
      projectLines("~/p"),
    )
  }
}
