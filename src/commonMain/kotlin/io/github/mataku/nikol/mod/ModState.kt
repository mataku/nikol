package io.github.mataku.nikol.mod

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ModAgent(val app: String, val name: String, val status: String, val unread: Boolean, val message: String)

@Serializable
data class ModTab(val id: Int, val name: String, val directory: String, val active: Boolean, val agents: List<ModAgent>, val session: String?)

@Serializable
data class ModWorkspace(val id: Int, val name: String, val active: Boolean, val tabs: List<ModTab>)

@Serializable
data class ModState(val workspaces: List<ModWorkspace>, val focused: Boolean)

fun modStateJson(state: ModState): String = Json.encodeToString(ModState.serializer(), state)
