package io.github.mataku.nikol.app.settings

import io.github.mataku.nikol.app.chrome.AGENT_ICON_FILE_NAMES
import io.github.mataku.nikol.lens.runtime.LensSvgFiles
import java.nio.file.Path

class AgentIconFolder(val folder: Path, private val files: LensSvgFiles = LensSvgFiles()) {
  fun read(): Map<String, String> = AGENT_ICON_FILE_NAMES.mapNotNull { name -> files.read(folder, name)?.let { name to it } }.toMap()
}
