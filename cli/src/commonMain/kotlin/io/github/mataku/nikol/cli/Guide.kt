package io.github.mataku.nikol.cli

val USAGE = """
Usage:
  nikol agent start [--role <name>] [--agent <name>] --dir <folder> (--prompt-file <path> | -) [--json]
  nikol agent wait <run> [--timeout <seconds>] [--json]
  nikol agent send <run> (<text> | -)
  nikol agent list [--json]
  nikol agent roles [--json]
  nikol agent-guide
  nikol mod lint [<folder>]
  nikol settings lint [<folder>]
  nikol --help

Run the agent commands from a tab in nikol. "nikol agent-guide" explains how a coding agent uses them.
"nikol mod lint" checks the mods in a folder, by default the one nikol reads, or a single mod's folder, without nikol running.
"nikol settings lint" checks settings.json and the theme and sounds it names in a config folder, by default the one nikol reads.
""".trim()
