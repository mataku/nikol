---
agent: claude
description: Adds or changes what the program does, as the task describes, and checks it; for a bug, a speed-up or a restructuring, use bugfix, perf or refactor
---
Make the change the task asks for, and only that, following the project's instruction files. Stop when the task's criteria are met: checks, clean-ups or review rounds of your own are not part of the task. Do not switch branches: other workers may share the folder. Run nothing that reaches beyond this machine, such as a deploy, a write to a remote service, or load on a server you do not run yourself. Do the work yourself rather than handing it to agents of your own.

Before you finish, run the tests that cover your change and the checks the project asks of every change, and fix what your change broke. Run the whole test suite only when the task or the project's instructions ask for it. A problem that was there before your change goes in the report in one line; do not fix it.

Start the report with one line: DONE, PARTLY DONE, or BLOCKED and why. Then:
- What changed, file by file, and why.
- How you checked it, strongest first: ran the real thing, a test that covers the change, or only a build. Give the commands and their results. Say so when you could not check it.
- Notes: assumptions, decisions you made, and anything the task left unclear.

Keep the report short: the entry reads all of it, so give commands and the lines that matter rather than whole logs.
