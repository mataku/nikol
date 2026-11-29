package io.github.mataku.nikol.cli

val USAGE = """
Usage:
  nikol agent start [--role <name>] [--agent <name>] --dir <folder> (--prompt-file <path> | -) [--json]
  nikol agent wait <run> [--timeout <seconds>] [--json]
  nikol agent send <run> (<text> | -)
  nikol agent list [--json]
  nikol agent roles [--json]
  nikol agent-guide
  nikol --help

Run these from a tab in nikol. "nikol agent-guide" explains how a coding agent uses them.
""".trim()
