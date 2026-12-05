# Themes

A theme sets the colors of the terminal (its default background and text, the 16 ANSI colors and the cursor) and of Nikol's own parts: the sidebar, the tabs, lens panels and popups, notices and dialogs. Pick one under Appearance in Settings (⌘,).

| Theme | Colors |
|---|---|
| Default | Nikol's own dark blue-gray |
| Light | GitHub's light colors |
| Dark | GitHub's dark colors |
| System | Light or Dark, following the macOS appearance as it changes |
| Neon | Default's background with brighter text colors and the icon's pink and cyan: a darker pink fills selected rows and menu items, the pink colors the cursor, and cyan the mark of an agent that finished and the borders of text fields |

A shell theme, such as fish's `fish_color_*` or a prompt like starship, picks which of the 16 ANSI colors to use; the theme decides what each of them looks like. Colors a program sets for itself (OSC 4, 10 and 11) stay when the theme changes. The selection is drawn by swapping the text and background colors, so Ghostty's `selection-background` and `selection-foreground` are not used.

## Your own themes

Put a theme file in `~/.config/nikol/themes/` (`$XDG_CONFIG_HOME/nikol/themes/` when `XDG_CONFIG_HOME` is set), and it shows in the Theme list under its file name. Settings has a button that opens the folder. The file is in Ghostty's format, so a Ghostty theme can be copied in as it is:

```
# A Ghostty theme: GitHub Dark Default, shortened
background = #0d1117
foreground = #e6edf3
palette = 0=#484f58
palette = 1=#ff7b72
palette = 2=#3fb950
palette = 3=#d29922
palette = 4=#58a6ff

# nikol's own keys
nikol-chrome = #161b22
nikol-agent-working = #e3b341
```

| Key | Sets |
|---|---|
| `background`, `foreground` | the terminal's default background and text, and the windows' background and text |
| `palette = N=#rrggbb` | color N, from 0 to 255 |
| `cursor-color`, `cursor-text` | the cursor, and the text under it; when left out, the cursor takes the text color and the text under it the background |
| `nikol-chrome` | the sidebar and tab bar; when left out, the background moved a little toward the text color |
| `nikol-accent` | the fill of a switch that is on, a slider and a link, and of a selected row and a lit menu item when `nikol-accent-dim` is left out; when left out, macOS's blue |
| `nikol-accent-dim` | the fill of a selected row and a lit menu item; the text on it turns black when the fill is light; when left out, `nikol-accent`, darkened when it is bright enough to glare over a whole row |
| `nikol-outline` | the borders of text fields, the find bar (⌘F) and a shortcut being recorded; when left out, text fields and the find bar take a faint line of the text color and a shortcut being recorded macOS's blue |
| `nikol-agent-blocked`, `nikol-agent-error`, `nikol-agent-unread`, `nikol-agent-working`, `nikol-agent-idle` | the marks beside agents; when left out, palette colors 1 (red), 5 (magenta), 4 (blue) and 3 (yellow), and for idle a color halfway between the text and the background |

Colors are written `#rrggbb` or `rrggbb`. Lines starting with `#` and other Ghostty settings, such as `font-family`, are skipped. Anything left out comes from the Default theme. A line Nikol cannot use, such as a color given by name (`red`), is skipped, and Settings lists its line number. A theme file is read again each time it is picked in Settings, so pick it again after editing it.

The `nikol-` keys are Nikol's own. Ghostty reports them as unknown, so keep such a file in Nikol's themes folder rather than sharing it with Ghostty.

The setting is saved in `settings.json` as `"theme"`: `null` for Default, `"Light"`, `"Dark"`, `"System"`, `"Neon"`, or a theme file's name. A file named Light, Dark, System or Neon is not listed, since those names always mean the built-in themes.
