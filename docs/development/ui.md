# Building the UI

How a screen of Nikol is laid out, so that it looks like the rest of Nikol and like macOS, and how its composables get their state. Read it before adding or changing a composable, a component in `ui/core/mac` or how a screen is laid out. Lint catches what a rule can name (the toolkit's components through `ForbiddenApi`, `AppState` passed to a composable through `ComposableParameterType`, a form's buttons laid out by hand through `FormButtonLabel`, a confirmation by a second click through `ClickTwiceConfirmation`, a number of dp in a padding, gap or corner through `SpacingLiteral`, an animation that never ends through `ContinuousAnimation`); this page holds what needs judgement.

## Start from a precedent

Before building, find the screen below that does the same thing, and build the new one the same way, with the same components. Build a new shape only when none fits, and ask the user first.

| Situation | Precedent | Where |
|---|---|---|
| Add or edit an item in the Settings window | A sheet over the window: `RoleSheet` and `TemplateSetSheet`, built on `Sheet` | `app/.../ui/RoleRows.kt`, `ui-core/.../ui/core/mac/Sheet.kt` |
| A form the user fills in while reading the terminals, or longer than a pane holds | A window of its own (`FormWindow`), one at a time for each kind of item, that asks before it drops what was typed: the project form and the Scheduler's task form. Its fields sit in `FormFields`, where the one long field (`FormArea` with `fills`) takes the height the others leave, so that it grows with the window and scrolls its own text; a field never gets a grip of its own to drag, which macOS forms do not have. Quitting does not ask, as it asks for nothing else in Nikol | `app/.../ui/FormWindow.kt`, `ProjectFormWindow.kt`, `TaskFormWindow.kt` |
| List, add or edit items in a pane of the main window | The pane keeps the list, and its "+" and each row's Edit… open the item's form in a window of its own, so that the list and the terminals stay in sight while it is written: the Scheduler | `app/.../ui/SchedulerPane.kt`, `app/.../ui/TaskFormWindow.kt` |
| Rows of labels and controls | `SettingsGroup` around the rows, `GroupDivider` between them; in the Settings window, `Section` and `SettingRow` | `ui-core/.../ui/core/mac/Groups.kt`, `app/.../ui/SettingsRows.kt` |
| The buttons under a form | `FormButtons` | `ui-core/.../ui/core/mac/FormButtons.kt` |
| Ask before something that cannot be undone | `Alert`, with `destructive = true` in its `AlertQuestion` when it deletes | `ui-core/.../ui/core/mac/Alerts.kt`; the Scheduler's `deleteTaskQuestion` |
| Add an item to a list | A "+" beside the list's heading: the sidebar's workspaces, the Scheduler's tasks | `examples/lenses/sidebar/main.js`, `app/.../ui/SchedulerPane.kt` |
| A pane beside the terminals | The side lenses' header row: `Spacing.grid(7)` high, the name small and semibold in the foreground color at 70%, `CloseCross` at its end when the pane has no tab-bar button to close it or its manifest's `side.closeButton` asks for one, on `theme.chrome` | `PanelView` in `lens/.../ui/LensPanelView.kt` |

A sheet is for the Settings window only. In the main window, a lens's web view in the side panel is a real macOS view drawn above Compose, so it would cover a sheet, and shortcuts such as Cmd+T would still reach the tabs behind it; a form there opens in a window of its own instead.

## macOS conventions Nikol follows

- **The buttons under a form.** The button that answers the form ends the row, filled with the accent; Cancel sits to its left; buttons that act without answering the form, such as Show in Finder, or that cannot be undone, such as Delete…, start the row, apart from the answers. `FormButtons` lays them out this way, so a form passes them to it rather than placing `MacPushButton`s by hand.
- **Something that cannot be undone** sits apart from the answers, at the start of the row, and asks with `Alert` before acting. Never confirm by changing a button's label until a second click: macOS never does, and a second click lands by habit before the new label is read.
- **A form's keys.** In a form's window, Escape or Command-Period cancels the form from any control, and Return in a text field presses the button that answers it; in a field of several lines Return is a line break, so Command-Return answers there, and while the input method composes text both keys are its own. Return answers from text fields alone: a button the keyboard is on takes Return as its own click, but not the repeats of a held key, which would answer the form from Cancel. A form wraps its content in `FormKeys` (`ui-core/.../ui/core/mac/FormKeys.kt`) and gets all of this; the rule itself is `formKey` (`ui-core/.../ui/core/FormKey.kt`).
- **Find in a form.** In a form's window, the terminal's Find commands, from the menu and from their keys, search the long field that has the keyboard (`FormArea` with `fills`): Find opens a bar over the field's top end corner with the look of the terminal's find bar (`FindBarFrame`), Find Next and Find Previous go down and up the matches, and Escape closes the bar, leaving the match selected, before a second Escape cancels the form. `FormWindow` hands the commands to `TextFinds`, and the field does the rest (`ui-core/.../ui/core/mac/TextAreaFind.kt`); the other fields are not searched, since they show all they hold.
- **The focus ring.** The text field with the keyboard has a ring in the theme's outline color, and so has a push button that Tab moved to, but not one that was clicked: macOS rings only the control the keys reached (`focusRing` and `keyboardFocus` in `ui-core/.../ui/core/mac/FocusRing.kt`).
- **Labels.** Buttons and menu items are in title case ("Show in Finder", "Add Template Set…"). A label ends with an ellipsis when the command asks for more before it acts, such as opening a form or an alert ("Edit…", "Delete…"), and without one when it acts at once ("Save", "Run Now").

## Spacing and corners

Paddings, gaps and layout sizes are multiples of 4dp, taken from `Spacing` in `ui-core`'s `ui/core/Spacing.kt` (`Spacing.s` is 8dp, `Spacing.grid(5)` is 20dp). Corners use `Corners` in the same file: 6dp for controls and rows (buttons, sidebar rows), 8dp for tabs and for surfaces that float over the window (popups, notices, tooltips). `SpacingLiteral` (`lint/code`) reports a number of dp written in `padding`, `spacedBy`, `PaddingValues` or `RoundedCornerShape`; one that must differ, such as a segment's corner kept concentric with its control's, takes `@Suppress("SpacingLiteral")` with the reason beside it. Values that are not spacing keep their own sizes: line widths, the shapes drawn on a canvas (the popup button's chevrons, a tab's close cross), the sizes of dots a lens chooses and the line through their centres, the 14dp agent icon (`AGENT_ICON_SIZE`), chosen by the user as the smallest size whose letters read well, and controls drawn to macOS's own size, such as the 26x15dp switch.

## How composables get their state

### Decisions live outside `ui`

Composables in `ui` turn toolkit events into plain calls, lay out, draw, and own toolkit concerns such as focus, frames, and timers. Decisions and the state behind them live in plain classes outside `ui` with their own unit tests; `ComposeOutsideUi` (`lint/architecture`) fails `./gradlew check` on an import of Compose or Skia outside the UI layer, which its `Rules.kt` names: the views' packages, the files that put the window together, and the site. For example, whether a click is reported to the program or starts a selection is decided by `app.input.PointerRouter`, and the view only forwards press, move, release, and scroll to it. When logic seems to need a composable, move the decision out and leave the view the toolkit call.

### A composable takes the values it shows, not `AppState`

Build what a component shows from `AppState` outside it, as plain data classes in `commonMain`, and pass those; name such a class `...Model`, which is how `ModelInCommonMain` (`lint/architecture`) knows to keep it in `commonMain`, so that Compose skips the component when its part of the state is unchanged. `AppState` changes several times a second while agents work, and a composable given all of it is redrawn on every change. For example, `TabBar` takes a `app.chrome.TabBarModel`, built in `Main.kt` once per state change. `ComposableParameterType` (`lint/architecture`, set in its `Rules.kt`) fails `./gradlew check` on a composable that takes `AppState`; only the window's roots, `AppWindow` and `AppContent`, which build the models, take it with `@Suppress`.

Compose compares such a value by `equals` only when it is stable; `build-logic/compose-stability.conf` declares the read-only collections and the interfaces they hold stable, which holds because state is copied and never mutated in place. Never pass a collection that is changed in place to a composable, since with that file Compose would treat the same instance as unchanged; `ComposableParameterType` reports a parameter declared with a mutable collection type such as `MutableList` or `ArrayList`, but not a mutable instance passed as a `List`, which only review catches. `ChromeStabilityTest` checks the models stay stable; `./gradlew compileKotlinJvm -PcomposeReports --rerun` writes the compiler reports to `app/build/compose-reports/`, which leave classes from `commonMain` unmarked even when stable.

The same holds for a `Modifier` or a function passed down: one made anew on every call is a new value, and the composable that takes it runs again. Remember a bound reference (`remember(file) { file::problemOf }`), and give a custom `Modifier` an element that compares equal for equal inputs, as `widthDp` (`app/.../ui/PaneHandle.kt`) does, rather than `Modifier.layout { }` with a new lambda.

### State holders

A composable that needs more than toolkit state gets a plain state holder: a class without Compose types, kept with `remember`, which the composable reads and forwards events to. Create one when the composable keeps state across events and decides with it, and at least one of these is also true:

- It wires several non-UI parts together, so that without a holder the composable would have to know their types. For example, `view.TerminalViewState` builds a `KeyRouter`, a `PointerRouter`, the IME composition, and the probe hooks around a `TerminalSession`, so that `TerminalView` does not have to.
- It applies a rule worth a unit test. For example, the first frame after a view attaches must read every row, because reading consumes libghostty-vt's change flags.
- Its lifetime differs from the composable's, for example when a view is detached and attached again as workspaces switch.

A holder only assembles and decides for its view. Terminal rules stay in the session and input rules in the routers; the holder calls them. Drawing caches that hold Skia objects, such as `ScreenRows`, stay with the view, so that the holder can be tested without a renderer. State that only changes how something looks, such as whether the view has focus, stays in the composable.

## Before and after building

- Before building a new screen, or changing the layout of one, write the layout in the design note, as an ASCII sketch or as "like" a precedent above, and have the user approve it.
- After building it, capture it as `make doc-shots` does (a scene in `app/src/jvmTest/.../docshots/`) and compare it with its precedent before showing it.
- After a UI change that the pictures in `docs/images/` show, run `make doc-shots` (`tooling.md`, "Pictures in the docs"); no test notices a picture that is behind.
