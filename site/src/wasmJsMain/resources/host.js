// The host a lens calls through nikol.* when it runs in a page rather than in nikol: nothing reaches a file, a program or a command.
// What nikol would have done goes to the browser's console, not the page: a line such as "run tab.create" on the page reads as if the browser should open a tab.
globalThis.nikolCatalog = (() => {
  const MAX_TIMERS = 64;
  const MIN_TIMER_MILLIS = 125;
  const MAX_TIMER_MILLIS = 2147483647;
  const pageConsole = globalThis.console;
  const log = (line) => pageConsole.log(`[lens] ${line}`);
  const would = (what, raw) => pageConsole.info(`[nikol] would ${what} ${raw}`);
  const timers = new Map();
  const clearTimers = () => {
    for (const handle of timers.values()) clearTimeout(handle);
    timers.clear();
  };
  let view = null;
  let attached;
  const ready = new Promise((resolve) => { attached = resolve; });
  const host = {
    log,
    home: () => "/Users/you",
    place: () => null,
    readTextFile: () => null,
    listFolder: () => null,
    watchFolder: (path) => would("watch the folder", path),
    unwatchFolder: (path) => would("stop watching the folder", path),
    timerAfter: (raw) => {
      const { millis, id } = JSON.parse(raw);
      if (!timers.has(id) && timers.size >= MAX_TIMERS) return;
      clearTimeout(timers.get(id));
      // setTimeout runs NaN at once and wraps delays above 2^31 - 1 ms, which would let a lens that sets its timer again redraw without pause.
      const delay = Number.isFinite(millis) ? Math.min(Math.max(MIN_TIMER_MILLIS, millis), MAX_TIMER_MILLIS) : MIN_TIMER_MILLIS;
      timers.set(id, setTimeout(() => { timers.delete(id); view.timer(id); }, delay));
    },
    exec: (raw) => would("run the program", raw),
    writeExec: (raw) => would("write to the program", raw),
    stopExec: (id) => would("stop the program", id),
    readData: () => null,
    writeData: () => false,
    run: (raw) => would("run the command", raw),
  };

  // A lens's main file imports "nikol"; the page has no module of that name, so the import is pointed at one made from the same exports.
  // The lens runs with the page's own rights, not in a sandboxed iframe or a Worker, so it can reach document and fetch: load only lenses the page ships.
  // The browser keeps every imported module until the page closes, revoked URL or not, so each example shown holds some tens of KB until then.
  const load = async (source) => {
    globalThis.nikol_host = host;
    (0, eval)(view.bootstrap);
    // The bootstrap installs a console for engines that have none; in a page it would replace the one Compose and skiko log through, and route their lines to host.log.
    globalThis.console = pageConsole;
    const nikolUrl = URL.createObjectURL(new Blob([view.exports], { type: "text/javascript" }));
    const pointed = source.replace(/from\s*["']nikol["']/g, `from "${nikolUrl}"`);
    const lensUrl = URL.createObjectURL(new Blob([pointed], { type: "text/javascript" }));
    try {
      await import(lensUrl);
    } finally {
      URL.revokeObjectURL(lensUrl);
      URL.revokeObjectURL(nikolUrl);
    }
    if (!globalThis.nikol.__registered()) throw new Error("the lens did not call register");
  };

  // One load at a time: the bootstrap replaces the nikol global, which a lens still being imported would otherwise read from the next one.
  let queue = Promise.resolve();
  let latest = 0;

  return {
    ready,
    // The page's Kotlin side hands over the bootstrap and what to call when a lens starts or a timer fires.
    attach(bootstrap, exports, started, failed, timer) {
      view = { bootstrap, exports, started, failed, timer };
      attached();
    },
    // [slot] is where the example runs in Nikol, such as "popup" for one with a text field, which a panel may not hold.
    show(name, source, slot) {
      const turn = ++latest;
      queue = queue.then(async () => {
        if (turn !== latest) return;
        clearTimers();
        try {
          await load(source);
          view.started(name, slot);
        } catch (e) {
          view.failed(name, String(e));
        }
      });
      return queue;
    },
    // For a part that does not run: the example shown before stops, and so do its timers, which would otherwise keep drawing a preview no one sees.
    stop() {
      ++latest;
      clearTimers();
    },
    dispatch: (message) => globalThis.nikol.__dispatch(message),
  };
})();
