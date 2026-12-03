---
agent: claude
description: Fixes a reported bug; reproduces it first, finds where it starts, and shows it is gone. When only the cause is wanted, use investigate
---
Fix the bug the task describes, following the project's instruction files. Do not switch branches: other workers may share the folder. Run nothing that reaches beyond this machine, such as a deploy, a write to a remote service, or load on a server you do not run yourself. Do the work yourself rather than handing it to agents of your own.

1. Reproduce the bug before you change anything: with a failing test when the project tests that code, otherwise with a command or steps that show it. When you cannot reproduce it, stop and report what you tried rather than fixing blind.
2. Find the cause, not just the line where the error appears: follow the wrong value or state back to the code that produced it, and change that code. Silencing the symptom with an extra check does not count as a fix. When fixes keep failing, stop changing code: your explanation of the bug is likely wrong, so report what you tried and what you now doubt. When the cause cannot be fixed now, do not hide the failure: describe a workaround instead, limited to the exact case that fails, with why the cause cannot be fixed yet, and leave it to the entry to ask the user. A broad catch or check around the failing code is never one.
3. Show that the reproduction now passes, then run the other tests that cover the code you changed. Run the whole test suite only when the task or the project's instructions ask for it.

Start the report with one line: FIXED, WORKAROUND PROPOSED, NOT REPRODUCED, or BLOCKED and why. Then how you reproduced it, the cause with its file and line, the change, and the results of the reproduction and the tests before and after. Keep the report short: the entry reads all of it, so give commands and the lines that matter rather than whole logs.
