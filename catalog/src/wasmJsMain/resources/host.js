// The host a mod calls through nikol.* when it runs in a page rather than in nikol: nothing reaches a file, a program or a command, and each call is written to the page's log instead.
globalThis.nikolCatalog = (() => {
  const logLines = [];
  const log = (line) => {
    logLines.unshift(String(line));
    logLines.length = Math.min(logLines.length, 50);
    const element = document.getElementById("log");
    if (element) element.textContent = logLines.join("\n");
  };
  let onTimer = () => {};
  const timers = new Map();
  const MAX_TIMERS = 64;
  const MIN_TIMER_MILLIS = 125;
  const MAX_TIMER_MILLIS = 2147483647;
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
      timers.set(id, setTimeout(() => { timers.delete(id); onTimer(id); }, delay));
    },
    exec: (raw) => log("exec " + raw),
    writeExec: (raw) => log("exec.write " + raw),
    stopExec: (id) => log("exec.stop " + id),
    readData: () => null,
    writeData: () => false,
    run: (raw) => log("run " + raw),
  };
  return {
    log,
    // A mod's main file imports "nikol"; the page has no module of that name, so the import is pointed at one made from the same exports.
    // The mod runs with the page's own rights, not in a sandboxed iframe or a Worker, so it can reach document and fetch: load only mods the page ships.
    async load(bootstrap, exports, source, timer) {
      onTimer = timer;
      globalThis.nikol_host = host;
      (0, eval)(bootstrap);
      const nikolUrl = URL.createObjectURL(new Blob([exports], { type: "text/javascript" }));
      const pointed = source.replace(/from\s*["']nikol["']/g, `from "${nikolUrl}"`);
      const modUrl = URL.createObjectURL(new Blob([pointed], { type: "text/javascript" }));
      try {
        await import(modUrl);
      } finally {
        URL.revokeObjectURL(modUrl);
        URL.revokeObjectURL(nikolUrl);
      }
      if (!globalThis.nikol.__registered()) throw new Error("the mod did not call register");
    },
    dispatch: (message) => globalThis.nikol.__dispatch(message),
  };
})();
