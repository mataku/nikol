// A popup that creates a git branch in the folder of the tab on screen: type its name, Enter runs `git switch -c <name>` there.
// The program runs in the lens, not in the tab, so it works while a coding agent holds the tab, and nothing is typed into it.
// The folder is the one the tab's shell reported, which any program's output in the tab can set: the popup shows it before Enter,
// and git runs with core.fsmonitor off, since a repository's config may name a program for it. The repository's hooks still run, as for `git switch` typed by hand.

// The tab that takes input: the active pane of the workspace on screen.
export function shownTab(state) {
  const workspace = (state.workspaces ?? []).find((one) => one.active);
  return workspace?.tabs.find((tab) => tab.active) ?? null;
}

export function createBranch(nikol) {
  const { ui } = nikol;
  const model = { name: "", running: false, failure: null };

  return {
    model,
    event(name, payload, state) {
      if (name === "change") {
        model.name = payload.text.trim();
        model.failure = null;
      }
      if (name === "key" && payload.key === "enter" && model.name !== "" && !model.running) {
        const tab = shownTab(state);
        if (!tab?.directory) {
          model.failure = "The tab on screen has not said which folder it is in";
          return;
        }
        model.running = true;
        model.failure = null;
        nikol.exec("create", { name: model.name, dir: tab.directory });
      }
      if (name === "exec") {
        model.running = false;
        // git says why on its last line, such as "fatal: a branch named 'x' already exists".
        const said = (payload.stderr ?? "").trim().split("\n").pop();
        if (payload.error === "invalid-params") model.failure = "Nikol refused that name or the tab's folder; the lens's log says which";
        else if (payload.error === "no-directory") model.failure = "The tab's folder is not on this Mac";
        else if (payload.error) model.failure = payload.error;
        else if (payload.code !== 0) model.failure = said || `git exited with code ${payload.code}`;
        else nikol.popup.close();
      }
    },
    render(state) {
      const tab = shownTab(state);
      const where = tab?.place ? `${tab.place}${tab.branch ? ` · ${tab.branch}` : ""}` : "No folder";
      const status = model.failure !== null ? ui.text(model.failure, { color: "status.blocked" }) : ui.text(model.running ? "Creating…" : `In ${where}`, { style: "dim" });
      return ui.column([ui.textField("name", "", { placeholder: "New branch name" }), ui.divider(), status], { padding: 12, gap: 8 });
    },
  };
}

if (globalThis.nikol?.exec) globalThis.nikol.register(createBranch(globalThis.nikol));
