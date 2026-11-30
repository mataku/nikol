package io.github.mataku.nikol.settings

import io.github.mataku.nikol.chrome.AGENT_ICON_FILE_NAMES
import io.github.mataku.nikol.mod.ModSvgFiles
import java.nio.file.Path

class AgentIconFolder(val folder: Path, private val files: ModSvgFiles = ModSvgFiles()) {
  fun read(): Map<String, String> = AGENT_ICON_FILE_NAMES.mapNotNull { name -> files.read(folder, name)?.let { name to it } }.toMap()
}
