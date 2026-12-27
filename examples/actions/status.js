// Shows `git status --short` of the folder of the tab on screen in a list, and copies the path chosen.
// One file is one action: copy it into the actions folder, and its name there, "status", is the action's name.
import { action, choose, exec, clipboard, tab } from "nikol";

action({
  async run() {
    const status = await exec(["git", "-c", "core.fsmonitor=false", "status", "--short"], { directory: tab.directory });
    if (status.code !== 0) throw new Error(status.stderr.trim());
    const lines = status.stdout.split("\n").filter(Boolean);
    if (lines.length === 0) throw new Error("Nothing changed");
    const chosen = await choose(
      lines.map((line) => ({ id: line.slice(3), detail: line.slice(0, 2).trim() })),
      { placeholder: "Changed files…" },
    );
    if (chosen !== null) clipboard.write(chosen.id);
  },
});
