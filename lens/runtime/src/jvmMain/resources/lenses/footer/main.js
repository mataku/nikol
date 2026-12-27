/// <reference path="../nikol.d.ts" />
// @ts-check
// nikol's footer: the branch of the shown tab on the left, and shortcuts you use often on the right.
// To change it, such as its font sizes, click Export beside it in Settings, under Appearance, or copy this folder into ~/.config/nikol/lenses/footer yourself, and edit it there; nikol then runs your copy.
// To hide the footer, put only a manifest.json with "enabled": false in that folder.

const SHORTCUTS = [
  ["app.shortcuts.toggle", "Shortcuts"],
  ["tab.create", "New tab"],
  ["workspace.create", "New workspace"],
  ["workspace.next", "Next workspace"],
  ["app.settings.open", "Settings"],
];

// The branch name, or the first 7 characters of the commit when no branch is checked out.
export function branchOf(head) {
  if (head === null) return null;
  const text = head.trim();
  const ref = /^ref: refs\/heads\/(.+)$/.exec(text);
  if (ref) return ref[1];
  return /^[0-9a-f]{7,}$/.test(text) ? text.slice(0, 7) : null;
}

// The folder that holds HEAD for the repository around directory: its .git folder, or for a git worktree the folder its .git file names.
export function gitFolderOf(directory, read) {
  let dir = directory.replace(/\/+$/, "");
  while (dir !== "") {
    if (read(`${dir}/.git/HEAD`) !== null) return `${dir}/.git`;
    const link = read(`${dir}/.git`);
    const target = link === null ? null : /^gitdir: (.+)$/m.exec(link);
    if (target) {
      const path = target[1].trim();
      return path.startsWith("/") ? path : `${dir}/${path}`;
    }
    dir = dir.slice(0, dir.lastIndexOf("/"));
  }
  return null;
}

export function shortcutsOf(keys) {
  return SHORTCUTS.flatMap(([command, label]) => {
    const key = (keys || []).find((k) => k.command === command && k.key);
    return key ? [{ command, key: key.key, label }] : [];
  });
}

function shownDirectory(state) {
  const workspace = (state.workspaces || []).find((w) => w.active);
  const tab = workspace && workspace.tabs.find((t) => t.active);
  return tab ? tab.directory : "";
}

let directory = null;
let gitFolder = null;
let branch = null;

// Only the repository on screen is watched: one left behind would wake the footer on every write an agent makes there, for a branch it does not show.
function readBranch() {
  const watched = gitFolder;
  gitFolder = directory ? gitFolderOf(directory, nikol.readTextFile) : null;
  branch = gitFolder === null ? null : branchOf(nikol.readTextFile(`${gitFolder}/HEAD`));
  if (gitFolder === watched) return;
  if (watched !== null) nikol.unwatchFolder(watched);
  if (gitFolder !== null) nikol.watchFolder(gitFolder);
}

function follow(state) {
  const shown = shownDirectory(state);
  if (shown !== directory) {
    directory = shown;
    readBranch();
  }
}

function view(shortcuts) {
  const ui = nikol.ui;
  const left = branch === null ? [] : [ui.row([ui.icon("branch", { size: 12, color: "dim" }), ui.text(branch, { style: "dim", fontSize: 12, grow: false, maxLines: 1 })], { gap: 4, height: 16 })];
  const right = shortcuts.map((s) =>
    ui.button(s.command, [ui.row([ui.text(s.key, { style: "dim", fontSize: 12, grow: false }), ui.text(s.label, { style: "dim", fontSize: 12, grow: false })], { gap: 4, height: 16 })], {
      tooltip: s.label,
      onClick: () => nikol.run(s.command, {}),
    }),
  );
  return ui.row([...left, ui.fill(), ...right], { gap: 12, height: 16 });
}

nikol.register({
  // The folder rather than the branch: the branch is read in render, which a new folder must reach to read it.
  key: (state) => [shownDirectory(state), shortcutsOf(state.keys)],
  event(name) {
    if (name === "folder") readBranch();
  },
  render(state) {
    follow(state);
    return view(shortcutsOf(state.keys));
  },
});
