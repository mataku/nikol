// Asks for a name and creates a git branch of that name in the folder of the tab on screen.
// git runs in the action, not in the tab, so this works while a coding agent holds the tab, and nothing is typed into it.
// A folder is one action too: its name, "new-branch", is what a key binding names, and manifest.json gives the name shown.
import { action, input, exec, tab } from "nikol";

action({
  async run() {
    const name = await input({ placeholder: "Branch name…" });
    if (name === null || name.trim() === "") return;
    // The tab's folder is what its shell reported, which any program's output in the tab can set; fsmonitor is off since a repository's config may name a program for it.
    const result = await exec(["git", "-c", "core.fsmonitor=false", "switch", "-c", name.trim()], { directory: tab.directory });
    if (result.code !== 0) throw new Error(result.stderr.trim().split("\n").pop());
  },
});
