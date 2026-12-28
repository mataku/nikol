# The terminal server

The programs in Nikol's tabs run under `nikol-terminal-server`, a Kotlin/Native program in `terminal/server/` that ships inside the app next to the `nikol` command. The app talks to it in the shapes of the `terminal:protocol` module. With **Keep programs running after Quit** on (Settings › General, off by default), Quit leaves the server and its programs running, and the next launch connects each saved tab to its program again. With the setting off, holding Option in the Nikol menu shows the other way to quit, and the reverse when it is on.

## Where things are

- The server: `TerminalServer` serves one app at a time, `PtyTerminal` runs one program, `VtEngine` keeps libghostty-vt's copy of its screen, and `EventRecorder` keeps what happened in it while no app shows it. They are in `posixMain`; what differs by OS is in `macosArm64Main` and `linuxX64Main`. `posixMain` is compiled for each target rather than once, since it calls C functions of its own (`nativeInterop/cinterop/`), and the Linux target is there for the app's tests alone.
- The protocol: `ControlMessage` and `ControlCodec` (the control socket), `EventLog` and `EventLogCodec` (the events sent after a snapshot), and `admits` (who may connect).
- The app: `app.process.TerminalServerClient` (the control socket), `app.process.RemoteProcess` (one terminal), `app.process.TerminalServers` (finds or starts the server, and is the app's `app.session.KeptServer`), and `persist.keptTabs` (which saved tab comes back how).

## The owner of a terminal's process

What owns a terminal's process sits behind `TerminalProcess` (`app/src/commonMain/.../terminal/`), an interface limited to output, input, resize, exit, the program in the foreground (its name is a tab's label, its process group finds an agent's session), the shell's working directory as the system sees it, and the shell's process id (a `nikol agent` call is matched to its tab by walking up its parent processes to a tab's shell). Keeping it to what a separate process can give is what let the owner move from inside the app to the server, so an addition to it must be something the server can answer over the protocol.

## The server's folder

The server lives in a folder of its own, created with mode 0700 and checked to belong to the user: `~/Library/Application Support/nikol/server` for the app in `/Applications/Nikol.app` (or `nikol.app`, its name before), and `server-<first 6 bytes of the SHA-256 of its executable's path>` for any other copy, so that a development build never reaches the terminals of the copy the user works in. Tests use a temporary folder. The folder holds the socket `terminals.sock` (0600), a `lock` file the server holds with `flock` so that a second server exits rather than take the socket's name, `ended`, the exits the server could not tell an app before it ended, and `log`, what went wrong while it ran, such as a program that could not start and the system's reason. The server's own output goes to `/dev/null`, so the log is the only place a failure shows; each server starts it afresh and writes at most 256 KiB to it.

The server is started by the app as a child it leaves behind, not through launchd, so that macOS shows no notification about an item running in the background. It ends once no app is connected and none of its terminals runs. It gives up its folder (writes `ended`, unlinks the socket, releases the lock) as soon as it stops, before it waits for the programs it closed, so that an app launched right after a quit can start a new one.

## Who may connect

Anyone who can reach the socket gets every tab's input and output, so the server takes one app at a time and refuses a peer that:

- is sandboxed, by its audit token (`sandbox_check_by_audit_token`, looked up at run time; the server refuses everyone when it is missing). A coding agent's sandbox is what keeps it from the other tabs, and a sandboxed agent that could connect would leave it.
- descends from a program in one of its terminals, which would otherwise get every other tab. The walk follows each process's current parent, so a program that leaves its tab by forking twice, or runs inside tmux, is reparented to launchd and is not caught. That is accepted: such a program is not sandboxed, so it already has the user's own rights (it could read the user's files or start an agent itself), and a sandboxed one is refused by the check above. A check by the peer's executable or code signature would not close it either, since an unsandboxed program can run the app's own executable with code of its own loaded.

On Linux, where only the tests run it, no call says whether a peer is sandboxed, so the server goes by the marks a sandbox leaves in `/proc` (`nikol_peer` in `linux.def`): it refuses a peer with a thread under `no_new_privs` or under more seccomp filters than the server, with other capabilities, in another namespace or root folder, or under another AppArmor or SELinux profile, and one it cannot read or that ended. Without root's rights a process enters Landlock or a filter only under `no_new_privs`, which it cannot take back. Missed, and accepted there, are a program of root's that enters Landlock without it, or as many filters as the server is under, and one whose AppArmor or SELinux profile lets it start a program outside the profile, which could then stand in for it. The check needs Linux 6.5, and tests that run under `no_new_privs` themselves are refused.

A peer that is admitted but closes before it says `Hello`, or does not say it within a second, sooner than an app gives up on a busy server, changes nothing: it frees the slot for the next app and leaves `Keep` and every terminal as they were, so that a stray connection while no app is open can neither end the programs kept after a Quit nor keep the next app from them.

The socket's path must fit `sun_path`. When the folder's path is too long for it, the app does not start a server and runs its terminals itself, and a server that could not listen ignores `Keep`, since no app could reach the programs it kept.

The default Codex sandbox cannot connect to any Unix socket, but Nikol's Codex workers run with network access, which can; the audit token tells both apart from the app.

## Connecting again

The first message on a connection is `Hello` with the app's protocol and libghostty-vt versions, answered by `Welcome` with the server's versions, the terminals it runs and those that ended while no app was connected. `Hello`, the first two fields of `Welcome`, `Keep` and `Shutdown` keep their shape in every version, so that an app can always learn a server's versions, and leave one of another version without ending its programs. `ProtocolShapeTest` fails when one of these changes, or when any other message or event does and `PROTOCOL_VERSION` was not raised. An app that finds a server of another version tells it to keep its terminals, leaves it, and runs its terminals inside the app.

Each saved tab holds its terminal's id (`SavedTab.live`, 128 random bits in hex). At launch `keptTabs` decides:

- A tab whose terminal runs connects to it and types nothing: a resume line would reach the running agent as a prompt.
- A tab whose terminal ended while Nikol was closed goes, as it would have at the exit.
- Any other tab starts a new shell and resumes its agent, as after any restart.
- With a server Nikol cannot use (busy with another app, or of another version), a tab that was kept starts a shell, resumes nothing, and is saved as it was.
- A worker connects again only with the agent that started it, which must also have kept running; its run keeps its rights and is not marked restored. A worker whose caller is gone is ended, as it would have been with the caller.
- A running terminal no saved tab names is ended rather than opened as a new tab: it might be a worker whose run is lost, and as an ordinary tab it would become a caller. The app ends it with `Discard`, which the server takes only for a terminal no app shows. A launch that restores no layout ends every kept terminal the same way, since no tab would come back to them.

Each copy of the app other than the one in `/Applications` also keeps its own `workspaces-<tag>.json`, with the same tag as its server folder: its tabs would not find the installed app's kept programs and would resume their agents a second time. The socket for `nikol agent` opens only once the tabs are back, so that a call that comes during the launch keeps waiting rather than find no tab for its caller.

The tabs' attaches start together on a few threads (`SessionHost.prepare`). Once every one has ended, the restore posts `RestoreTabs`, and each tab is built from its snapshot on the UI thread, which then never waits for the server. Until then the window shows no workspace, nothing is saved, the socket for `nikol agent` stays closed, and a workspace asked for (`workspace.create`, `agent.resume`) waits and opens after the restored ones; a quit meanwhile builds no tabs and leaves the saved layout and the kept programs for the next launch. A tab created with a live id that was not prepared starts a new shell rather than attach on the UI thread. An attach that fails or times out closes its socket without `Close`: the program is the user's, and the server takes the closed socket as the app leaving it.

Each terminal's output and input go over a socket of its own, which the server hands to the app with `Opened` or `Attached`. The server keeps its copy of that socket until the app answers `Received`, and the app answers for every socket it is handed, also one it closes unread. Closed at once, the socket's only reference would be the message in flight, and macOS's collector of descriptors in flight could discard it while other Unix sockets close: under load, with many terminals starting and ending, a terminal then lost all its output while its program ran on (`TerminalServerTest.manyTerminalsRunSideBySide` failed in about a third of runs on a loaded Mac). Until the copy goes, the app closing its own socket does not tell the server that it left, so the server also lets go of it when `Opened` or `Attached` could not be sent and, before anything else, when the app hangs up: otherwise a snapshot or output being written to a socket nobody reads would wait for ever and hold the terminal. For the same reason one connection cannot attach a terminal twice, since a `Received` for the earlier id would let go of the copy kept for the later one.

The server takes the next app as soon as the last one hangs up, before it has let go of that one's terminals, so that a terminal it has to wait for cannot keep the next app out. Each link and each kept copy of a socket therefore carries the number of the connection it was made for, and letting go for one connection leaves what a later one has alone.

An attach is answered with the terminal's snapshot (`ghostty_snapshot_encode_alloc`), then its event log, then its output. The server feeds its own copy of the screen, passes output to the app and takes a snapshot under one lock, so the snapshot meets the output without a gap or an overlap, also in the middle of an escape sequence. The snapshot brings back the screen, the scrollback, the alternate screen, modes, the title and the OSC 7 directory.

## What happened while Nikol was closed

Agent status comes only from OSC 7501, and libghostty-vt does not keep the reports, so the server records for each terminal the reports (taken as the app takes them: from the shell only a clear), prompt starts, changes of the program in front (looked at on the same events as the app's, by `ForegroundEvents`: input it writes, the shell's signals and the end or exec of the program in front, so that a server with no app does not wake while nothing changes), and where the app stopped showing it. Each event carries its age. The log is cut at 1024 events and 512 KiB of text, oldest first; the program in front where it was cut comes back at its head. The app applies the events through the same rules as live ones (`AppStore.replay`), before any output, without checking the shell in front again. What came before the app last showed the terminal is marked seen and shows no notice; what came after makes the notices it would have made, once.

## nikol agent while Nikol is closed

The `nikol` command in a Nikol tab (`TERM_PROGRAM=nikol`) that cannot reach the app runs in a kept terminal, so it waits for the app to open again rather than fail. A request that could not connect is sent once the app answers. One whose connection dropped after it was sent is sent again only for `wait`, `ask`, `list` and `roles`, which the app answers the same way twice; `send` would type its text twice. A `wait` keeps its own timeout across the gap and ends as a timeout, so that the caller runs it again.

## Memory

The server keeps its own copy of each screen, with the same scrollback as the app (`EngineSettings.SCROLLBACK_BYTES`, 10 MB) and up to 64 MiB of an unfinished escape sequence, which a snapshot taken in the middle of one needs. While the app is open, every scrollback is held twice. Measured on 2026-12-02: 7.3 MiB with no terminals, 17 MiB with 20 idle shells, and 210 MiB with 20 more whose scrollback is full; attaching to all 40 took 0.8 s.

The app does not check who listens at `terminals.sock`: only the user can create a socket in the 0700 folder, and a program of the user's that did so while no server holds the folder could equally read the user's files.

## Not done

- Finding the server runs on the thread that opens a tab, the UI's for a new tab. Right after a quit that kept the programs, the server still holding the earlier app hangs up at once, and the app tries ten times 200 ms apart (`BUSY_RETRIES` in `TerminalServers`), about two seconds. Right after a quit that kept none, the server has unlinked its socket but may still hold the folder's lock for a moment, so a new server exits at once with `FOLDER_HELD_EXIT`; the app takes that exit status as `FolderHeld` and looks for a server again within the same ten pauses, and a folder still held after them is unreachable, like a busy server. A server that accepts and never answers, or a new one that does not greet, holds it for `WELCOME_TIMEOUT_MILLIS` (5 s) on each try. Opening tabs from a background thread would change how every tab starts, so it is left until a tab can show itself before its terminal exists.
- A chunk of output with a status report (OSC 7501) other than a clear asks the server for the foreground program once, on the thread that reads the output, before the chunk is drawn, so that the report is matched with the program that sent it. A server that is slow to answer delays that chunk by up to `FOREGROUND_TIMEOUT_MILLIS` (1 s). Asking on the UI thread instead, as before, cost the same round trip for every report.
- The queue of what the app types into a terminal has no limit. Only the user's keys and pastes and `nikol agent send`, which is limited to the prompt's size, reach it; replies to a program's queries go through `WriteQueue.reply` in the server and `MAX_PENDING_REPLY_BYTES` in `PtyProcess`, which drop them past their limit.
- A slow app is not caught up by a fresh snapshot: the server writes output to the app's socket as it comes, as before keeping existed.
- A server of another version, or one busy with another app, is left running, and the app runs its terminals inside itself. Tabs that were kept start a shell and resume nothing, since their agents may still run there, and are saved as they were, so that a later launch that can use the server connects to them. There is no way yet to replace a server of another version from the app (`Shutdown` keeps its shape for that); its programs stay until it is ended by hand.
