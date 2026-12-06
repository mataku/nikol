# The lens server

A lens's JavaScript runs in QuickJS, which is C, called through quickjs-kt. A bug in either that corrupts memory takes down the process it runs in, whatever the lens does. `nikol-lens-server`, a Kotlin/Native program in `lens-server/`, runs every lens of the app in a process of its own, so that such a bug ends the lens server and leaves the window and the terminals running. The app talks to it in the shapes of the `lens-server-protocol` module, over the server's stdin and stdout.

Every lens runs in it: the app starts it at launch and gives `LensRuntime` engines in it through `lens.LensServers`. Only when it cannot be used do Nikol's own lenses run in the app, through `QuickJsEngine` (below).

One server runs every lens, rather than one server per lens. A server takes 12 to 15 MB, almost all of it the Kotlin/Native runtime and its heap, while ten lenses in one server took 18 MB. The cost is that a server that ends takes every lens with it, and each of them is loaded again; a lens that runs too long or allocates too much is stopped inside the server without ending it, so that only a bug in native code or a server that stops answering ends it.

## Where things are

- The server: `main` (in `Main.kt`) reads frames and routes them by lens, `LensRouter` keeps which worker runs which lens, and `LensWorker` runs one lens at a time in QuickJS on a thread of its own.
- The protocol: `LensFrames.kt` (the frame: length, kind, lens, body) and `LensMessages.kt` (the JSON bodies and the dispatch body).
- The app: `lens.LensServerClient` (the process, a reader and a writer thread, and a queue per lens) and `lens.LensServerEngine` (a `LensEngine` for one lens). `lens.HostCalls` reads and checks a lens's host function arguments for both engines, so that a lens is checked the same way wherever it runs.
- Starting it: `lens.LensServers` (one server for the app, started again after it ends, and what runs when it cannot be used), passed to every `LensRuntime` as its `LensEngines`, and `process.LensServerProcess` in the app (finds the executable and starts it).

## Frames

Each frame is its body's length (4 bytes), its kind (1 byte), the number of the lens it is for (4 bytes) and the body, big-endian. The app numbers lenses from 1; 0 is the server itself. The server says `HELLO` with its protocol version first, and the app uses a server only when the version is its own (`LENS_SERVER_PROTOCOL_VERSION`): `make install` replaces the bundle under a running app, which could then start the new server. Raise the version whenever a frame or a message changes shape; `HELLO` keeps its shape in every version.

A lens is made with `OPEN` (its limits, `nikol.home` and `nikol.place`), loaded with `LOAD` (its main file) and called with `DISPATCH` (the time limit and the message). While it runs, the server sends `CALL` for a host function whose value the lens waits for (`readTextFile`, `listFolder`, `readData`, `writeData`) or for a file it imports, and the app answers with `ANSWER`; the other host functions come as `POST`. The call ends with `OK` (the reply) or `FAIL` (the message, and whether the lens is stopped). `CLOSE` drops a lens, also while it waits for an answer.

## The server

- **It opens no file.** The app reads the lens's files, including the ones it imports, and every file a host function names, with the checks it applies today, so that the server could later run in a sandbox without file access.
- **One worker thread per lens, kept for the next lens.** Each worker has a 16 MB stack, which QuickJS's `maxStackSize` (4 MB) stays well below, so that deep recursion throws rather than overflowing the thread. A worker is not ended when its lens closes: on Kotlin/Native a thread that allocated Kotlin objects keeps about 100 KB after it ends, which made 1,000 lenses grow the server from 17 MB to 654 MB when each had a thread of its own. `MAX_LENSES` (32) bounds the lenses and so the threads.
- **One `runBlocking` per worker for its whole life.** On Kotlin/Native each `runBlocking` keeps about 32 bytes after a full collection, so one per call grows the server without end. A worker waiting for an answer blocks on its queue (`FrameQueue`, a mutex and a condition) rather than suspending, since a host function cannot suspend.
- **The bootstrap ends on `undefined`.** quickjs-kt 1.1.x on Kotlin/Native writes a pointer into a zero-length array when an evaluation's result is an object, and the bootstrap's last value is the `nikol` object. The server never asks for an object result; dispatches return a string.
- **It ends with the app.** The main thread does nothing but read stdin, so the server exits the moment the app's end of the pipe closes, also while a lens runs in a worker. It also watches the app with kqueue (`EVFILT_PROC`, `NOTE_EXIT`), for the case where another process came to hold the app's end of the pipe and the end of file never comes. The app passes its process id as `--parent`: a server that starts after the app ended would find launchd as its parent, which never ends, so it exits when its parent is not the one named.
- **Its stdout carries frames only.** It moves stdout to another descriptor at start and points descriptor 1 at stderr, so that whatever the runtime or quickjs-kt prints cannot break a frame.

## The app's side

The server is untrusted, since a lens could take it over: a frame over `MAX_FRAME_BODY_BYTES`, of an unknown kind, of a kind only the app sends, a malformed message, a `POST` of a host function whose value the lens waits for, or a `CALL` of a function that is not one, ends it. A reply is checked against the lens's `replyChars` again, and a failure's message is cut to `outputChars`.

`LensServerEngine` runs each call on a thread of the engine and waits for it with the call's limit plus a second, as `QuickJsEngine` does. The host functions run on that thread too, so that one that never returns, such as `readTextFile` on a network mount that stopped answering, cannot hold `LensRuntime`. When the wait runs out:

- if the app's own host function is what runs, answered or posted (`watchFolder` reaches the disk too), only the lens stops: the server is fine, so it gets `CLOSE` and the engine's thread is left behind, as `QuickJsEngine` leaves its own;
- otherwise the server stopped answering, and the app kills it. That lens is stopped; every other lens fails with `LensResult.Failed.serverEnded`, which marks a lens that the server's end took with it rather than one that failed itself.

Frames are written by one writer thread from an unbounded queue, so that a lens sending a large `LOAD` to a server that stopped reading waits on its own deadline rather than on a full pipe, which would hold every other lens behind it.

The reader runs ahead of a lens, whose thread handles each host function in turn, so the frames waiting for one lens are bounded by their bytes (`Inbox`, two of the largest frames): a lens posting large arguments in a loop, or a server taken over, would otherwise fill the app's memory, which an engine in the app never could, since there a host function runs inside the lens's own call. Past the bound the app ends the server. The server also sends at most 1,000 posts in one call, beyond `console.log`'s own limit, and fails the call when it left some out. When a lens stops, what still waits for it is dropped, so that nothing it posted runs after it stopped, such as an `exec` that no one would then stop.

The app must read the server's stderr or pass it on (`ProcessBuilder.Redirect.INHERIT` or a file): the server points its stdout there too, and a pipe nobody reads fills at 64 KB and stops every worker that prints.

## Left as they are

- **A taken-over server can act for any lens in it.** It can send a lens's number on its frames, and so call another lens's host functions, such as `run` while that lens handles a click. It gains little by that today. A lens is trusted code, like an editor's extension: `exec` runs any program without asking, so a hostile lens needs no bug to do harm. A bug in QuickJS matters when a trusted lens reads data from elsewhere, such as a Markdown file in a cloned repository or a tab title an ssh session sent, and that data takes the server over; the server then runs with the user's rights and can start programs itself, which is more than any lens's number gives it, and no more than a QuickJS taken over in the app has today. A sandbox for the server does not change that alone: a server without file access or programs could still post `exec` under its own lens's number, which every lens may. Keeping a taken-over server in would take the app limiting what each lens may ask for, such as programs a lens declares in its manifest; lens numbers matter only after that, and lenses of different trust, such as the bundled ones and the user's, would then need servers of their own.
- **A close does not interrupt a worker that is evaluating.** The worker goes back to the router at once, so a lens opened right after would wait behind it. It cannot happen: the app waits for one call of a lens at a time, and when it gives up waiting it ends the whole server.
- **Ends spaced more than a minute apart start the server again for the whole launch.** A lens that crashes the server every 30 seconds keeps it starting about twice a minute, each time loading every lens again, without reaching three ends within a minute. A start takes a few milliseconds and a server 12 to 15 MB, and catching it would mean guessing the lens, which Nikol does not do (above).
- **A dispatch copies its message twice more** (the dispatch body and the frame). A sidebar's state is about 9 KB, and the whole round trip added 0.09 ms to a sidebar's render at p95 when measured.

## Starting it, and when it ends

`AppLenses` starts the server at launch, on a thread of its own, rather than with the first lens, so that the sidebar, the footer and the header's lenses do not wait for it. `LensServerProcess` finds `nikol-lens-server` as the terminal server is found, through `nikol.lensServer` in development and tests or in the app's resources, and starts it with:

- `--parent` and the app's process id, which the server watches;
- an empty environment: the server needs no variable, and the user's shell may hold secrets, such as API keys, that the process running lenses has no business holding;
- its stderr passed on, since a pipe nobody reads would fill and stop every worker that prints.

When the server ends, every lens in it fails with `serverEnded` or hears of it through the engine's `onServerEnded`, and `LensRuntime` loads it again at once, through the same check as a change of its files. It is not recorded as a lens that failed, which would wait for its files to change, and a user's sidebar does not give way to Nikol's own, since the server may have ended for another lens's sake. The lens starts over: its variables are gone, and its programs and terminals end as on any load; a program it starts in `start` or from a timer starts again, while one a click started does not.

Nikol does not guess which lens made the server end. A lens is stopped only when it is known to be the cause: it ran past its limit inside the server, the app killed the server because that lens's call did not come back, or the server sent what it should not for that lens or piled up more than the bound of frames for it. Such an end is for that lens's sake (`LensServerClient.endedForALens`): the lens hears `Incoming.Blamed` and stops, and the others load again. `LensServers` starts the server again for the next lens, and gives up after it ended 3 times within a minute for no lens's sake, so that a lens that keeps crashing it cannot keep the app starting it; ends for a lens's sake are not counted, since that lens is stopped and a few slow lenses would otherwise leave the user's lenses without a server for the rest of the launch. It also gives up at once when the server does not start or speaks another version, which another try would not change.

Once it gave up, for the rest of the launch, Nikol's own lenses run in the app through `QuickJsEngine`, as before the lens server, so that the sidebar stays; the user's lenses stop and show why. A user's sidebar that stops so gives way to Nikol's own, as when it fails itself. Nikol's own means a lens in `BUNDLED_LENSES`, in its place in the bundled lenses' folder, whose main file is what the app ships (`shippedLensFile`): that folder can be written by anything with the user's rights, a lens server taken over included, which could otherwise place code there, crash the server three times and have that code run in the app.

`LensServers.close` does not wait for a server that is still starting, which may wait up to five seconds for its hello: it runs on the UI thread at Quit. A server started after the close closes itself there, and no engine is made after it.

## Tests

`EngineContractTest` and `BadLensContractTest` hold what every engine must do; `QuickJsEngineTest` and `BadLensTest` run them in the app, and `LensServerEngineTest` and `LensServerBadLensTest` in a lens server, where each test also checks that the server did not end: a crashed server comes back as a failure too, which the bad lens tests would otherwise take as the lens's own. `LensServersTest` covers starting the server, starting it again, giving up after 3 ends within a minute but not counting ends for a lens's sake, Nikol's own lenses running in the app then, and a close that does not wait for a server starting; `LensRuntimeServerTest` covers a lens loading again when its server ends, a user's sidebar staying, what a lens shows when there is no server, and a bundled lens changed on disk not running in the app. `LensServerTest` covers what only a server goes through: ending, stopping, a stuck host function, answered or posted, a lens that keeps calling after it was closed, a flood of posts, a server that piles up frames for a lens, a frozen server and a large load, another version, a malformed frame, the end of the app, also while a lens runs, the lens limit, threads kept across 600 lenses, and four lenses drawing at once.

The tests start the server from `lens-server`'s debug build with an empty environment, as the app will, and under macOS's malloc checks (`MallocStackLogging=1`), which stop it on a heap overrun that would otherwise go unseen: without the bootstrap's `undefined`, every test that loads a lens fails there.
