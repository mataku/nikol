# Settings

Nikol keeps its settings in `settings.json` in its config folder: `$XDG_CONFIG_HOME/nikol`, or `~/.config/nikol` without it. Settings writes the file as you change things, and you can edit it by hand or link it from a dotfiles repository; Nikol follows the link when it saves. Theme files go in `themes/` next to it (see [Themes](themes.md)), your own notice sounds in `sounds/`, your own agent icons in `icons/`, lenses in `lenses/` (see [Lenses](lenses/README.md)), and the Scheduler's tasks in `scheduled-tasks.json` (see [Scheduler](scheduler.md)).

A key Nikol cannot read is left out and its default used, so that one typo does not cost the rest of the file; Settings then says so, and keeps a copy of the file as `settings.json.bak` before it next saves. A file that cannot be read at all, or is larger than 256 KB, leaves every setting at its default, and Nikol does not save over it.

## Interface text

The Interface section sets the font of Nikol's own text outside the terminal (the sidebar, the tabs, lens panels and popups, and notices) and its letter spacing. Letter spacing is a percentage of the font size, as design tools such as Figma give it, from -5 to 10, and is saved as `"interfaceLetterSpacing"`; 0, the default, keeps the font's own spacing. The Settings window itself keeps the system's look and does not follow these settings.

The size of that text is not a setting: the tab bar, the footer and the sidebar each have their own room for text, so one size for all of them fits none. The header, the footer, the sidebar and the list of projects are lenses, and each names the size of every text it draws. To change them, click Export beside one under Header, Footer, Sidebar and Projects in the Appearance section: Nikol copies its own lens into `lenses/` as `header`, `footer`, `sidebar` or `projects`, never over a folder already there, and from then on runs your copy, unless another lens of yours already takes that place, where each `fontSize` is yours to change (see [Components](lenses/components.md)). A newer Nikol does not update a copy; delete its folder to go back to Nikol's own. An `"interfaceFontSize"` left in `settings.json` from an earlier Nikol is ignored and goes when Settings next saves the file; `nikol settings lint` names it until then.

## Sidebar

The Sidebar setting in the Interface section chooses how the sidebar lists agents. Agents under workspaces, the default, shows one list of workspaces, each followed by the agents running in it, which start at the same edge as the workspace names, with workers one step further in under the agent that started them; every workspace name is in bold there and the ones not on screen are faded, so that only the agent on screen is filled. Workspaces and agents apart shows the workspaces at the top and every agent in a list of its own below, under the name of its workspace. It is saved as `"sidebar": { "layout": "nested" }` or `"split"`; another value is left out, as any key Nikol cannot read, and the sidebar shows the agents under their workspaces. A sidebar lens that draws only one of the two can fix it in its manifest (see [The sidebar](lenses/sidebar.md)); Settings then shows the choice as set by that lens, and it cannot be changed while the lens runs.

## Workspace order

The Workspace order setting in the Interface section chooses the order of the workspaces in the sidebar, in the Workspace menu and for ⌘1 to ⌘9, Next workspace and Previous workspace. Manual, the default, keeps them where you drag them, new ones last. Last updated first moves a workspace to the top when you type or paste in one of its terminals, when you make a new one, and when an agent in it stops working: it is done, it failed, or it asks for input. An agent that starts or keeps working moves nothing, so workspaces whose agents all work stay where they are. An agent's stop moves its workspace once for each time you type in its tab, and once for a new tab: an agent that works and stops again on its own, such as one on a loop, stays where it is until you type there, so that a program printing status reports cannot keep changing where ⌘1 to ⌘9 lead. Opening a workspace, scrolling and clicking leave the order as it is, as does a worker that stops, since it reports to the agent that started it. In this order the sidebar lists the agents of each workspace the same way, the one updated last first, a new tab included, each with the workers it started and the panes of a split tab together; typing in a worker moves the agent that started it. The tab bar and the keys that switch tabs keep the order you drag the tabs into. What agents did while Nikol was closed does not change the order either. Workspaces cannot be dragged then, and ⌘1 to ⌘9 reach other workspaces as the order changes. Your manual order is kept and comes back when you choose Manual again. The button beside the sidebar's Workspaces heading opens a menu with the same two choices. It is saved as `"workspaceOrder": "manual"` or `"recent"`; the order itself is kept with the open workspaces while Restore workspaces is on.

## Agent icons

The sidebar, the tabs, the pane headers and the new tab menu mark Claude Code with "Cc" and Codex with "Cx". To show an icon of your own instead, put an SVG named after the agent in `icons/`: `claude-code.svg` or `codex.svg`. A file named `claude-code-dark.svg` or `codex-light.svg` is used with dark or light themes only, and comes before the file for both. Nikol draws the file at 14 points with the colors the file sets, without tinting it to the theme, reads it at launch and again when Settings opens or closes, and leaves out a file larger than 64 KB, one that links outside `icons/`, or one it cannot read, showing the letters instead.

Nikol does not ship such files: the agents' logos belong to their makers, whose terms do not allow Nikol to hand them out.

## Checking settings without Nikol

`nikol settings lint` checks `settings.json` in the config folder Nikol reads, without Nikol running, so it also works on a dotfiles checkout before it is linked. Give it another config folder to check that instead: `nikol settings lint ~/dotfiles/nikol`. Like `nikol lens lint`, it prints one line per problem with the file, and exits with 1 when it finds any. A folder without `settings.json` has nothing to check, since Nikol then uses its defaults.

It reports:

- a `settings.json` that is not a regular file, is not JSON, or is larger than 256 KB
- a key Nikol does not know, at any level, such as `"fontsize"` or `"notices.done.enabld"`, and one it no longer has, `"interfaceFontSize"`, with what replaces it
- a value Nikol cannot read and leaves out, such as `"copyOnSelect": "yes"`
- a font size or letter spacing Nikol brings into range
- a shortcut Nikol cannot follow: an unknown command, a key it cannot read or without ⌘, ⌥ or ⌃, a shortcut that cannot be changed, a key another shortcut already has, and a popup shortcut whose `args.id` is not an enabled popup lens in `lenses/`; an action's shortcut (`action.run`, see [Actions](actions.md)) is read without looking for the action
- a worker permission Nikol does not know, a `workers.idleLimit` below 1, and an added agent without a `program`
- a `theme` that is neither a built-in theme nor the name of a file in `themes/`, and a theme file that is missing or has lines Nikol cannot read
- a notice sound that is not a built-in one or is missing from `sounds/`

System sounds are not checked, since they depend on the Mac Nikol runs on.
