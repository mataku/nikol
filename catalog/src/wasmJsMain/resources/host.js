// The host a mod calls through nikol.* when it runs in a page rather than in nikol: nothing reaches a file, a program or a command, and each call is written to the page's log instead.
globalThis.nikolCatalog = (() => {
  const MAX_LOG_LINES = 50;
  const MAX_TIMERS = 64;
  const MIN_TIMER_MILLIS = 125;
  const MAX_TIMER_MILLIS = 2147483647;
  const logLines = [];
  const log = (line) => {
    logLines.unshift(String(line));
    logLines.length = Math.min(logLines.length, MAX_LOG_LINES);
    const element = document.getElementById("log");
    if (element) element.textContent = logLines.join("\n");
  };
  const clearLog = () => {
    logLines.length = 0;
    const element = document.getElementById("log");
    if (element) element.textContent = "";
  };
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
    watchFolder: (path) => log("watchFolder " + path),
    timerAfter: (raw) => {
      const { millis, id } = JSON.parse(raw);
      if (!timers.has(id) && timers.size >= MAX_TIMERS) return;
      clearTimeout(timers.get(id));
      // setTimeout runs NaN at once and wraps delays above 2^31 - 1 ms, which would let a mod that sets its timer again redraw without pause.
      const delay = Number.isFinite(millis) ? Math.min(Math.max(MIN_TIMER_MILLIS, millis), MAX_TIMER_MILLIS) : MIN_TIMER_MILLIS;
      timers.set(id, setTimeout(() => { timers.delete(id); view.timer(id); }, delay));
    },
    exec: (raw) => log("exec " + raw),
    writeExec: (raw) => log("exec.write " + raw),
    stopExec: (id) => log("exec.stop " + id),
    readData: () => null,
    writeData: () => false,
    run: (raw) => log("run " + raw),
  };

  // A mod's main file imports "nikol"; the page has no module of that name, so the import is pointed at one made from the same exports.
  // The mod runs with the page's own rights, not in a sandboxed iframe or a Worker, so it can reach document and fetch: load only mods the page ships.
  // The browser keeps every imported module until the page closes, revoked URL or not, so each example shown holds some tens of KB until then.
  const load = async (source) => {
    globalThis.nikol_host = host;
    (0, eval)(view.bootstrap);
    const nikolUrl = URL.createObjectURL(new Blob([view.exports], { type: "text/javascript" }));
    const pointed = source.replace(/from\s*["']nikol["']/g, `from "${nikolUrl}"`);
    const modUrl = URL.createObjectURL(new Blob([pointed], { type: "text/javascript" }));
    try {
      await import(modUrl);
    } finally {
      URL.revokeObjectURL(modUrl);
      URL.revokeObjectURL(nikolUrl);
    }
    if (!globalThis.nikol.__registered()) throw new Error("the mod did not call register");
  };

  // One load at a time: the bootstrap replaces the nikol global, which a mod still being imported would otherwise read from the next one.
  let queue = Promise.resolve();
  let latest = 0;

  return {
    log,
    ready,
    // The page's Kotlin side hands over the bootstrap and what to call when a mod starts or a timer fires.
    attach(bootstrap, exports, started, timer) {
      view = { bootstrap, exports, started, timer };
      attached();
    },
    show(name, source) {
      const turn = ++latest;
      queue = queue.then(async () => {
        if (turn !== latest) return;
        clearTimers();
        clearLog();
        try {
          await load(source);
          view.started(name);
        } catch (e) {
          log("the mod did not load: " + e);
        }
      });
      return queue;
    },
    dispatch: (message) => globalThis.nikol.__dispatch(message),
  };
})();
