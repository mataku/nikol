package io.github.mataku.nikol.run

import kotlinx.serialization.Serializable

@Serializable
data class AgentDefinition(
  val program: String,
  val args: List<String> = emptyList(),
  val writableDirFlag: String? = null,
  val reportsStatus: Boolean = true,
  /** How a model and an effort are passed, with `{value}` for the value; null when the agent takes none. */
  val modelArgs: List<String>? = null,
  val effortArgs: List<String>? = null,
  /** The flag that takes settings as JSON, through which nikol allows writing the report; null when the agent can already write there, and "" to turn it off in a replacement of a default. */
  val settingsFlag: String? = null,
)
