package io.github.mataku.nikol.cli

val USAGE = """
Usage:
  nikol agent start [--role <name>] [--agent <name>] --dir <folder> (--prompt-file <path> | -) [--json]
  nikol agent wait <run>... [--timeout <seconds>] [--json]
  nikol agent answer <run> (<text> | -)
  nikol agent send <run> (<text> | -)
  nikol agent close <run>...
  nikol agent ask (<text> | -) [--timeout <seconds>]
  nikol agent list [--json]
  nikol agent roles [--json]
  nikol agent-guide
  nikol lens lint [<folder>]
  nikol settings lint [<folder>]
  nikol --help
  nikol --version

Run the agent commands from a tab in Nikol. "nikol agent-guide" explains how a coding agent uses them; a worker can only ask the agent that started it.
"nikol lens lint" checks the lenses in a folder, by default the one Nikol reads, or a single lens's folder, without Nikol running.
"nikol settings lint" checks settings.json and the theme and sounds it names in a config folder, by default the one Nikol reads.
""".trim()
