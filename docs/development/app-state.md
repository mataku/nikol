# App state

How commands become state changes, and where the rules behind them live. Read it before changing `state/` or `agent/AgentRecords.kt`, or adding a command. The rule that every change goes through a named command stays in `AGENTS.md`.

The state does not know the UI, and the views know the state's words, such as `Command` and `TabId`, but neither the whole state nor the store: a view is given the values it shows and a function that runs a command. `Main.kt` and `AppWindow.kt`, which put the window together, are where the two meet. Three tests of `lint/architecture` hold this: `StateIndependentOfUi` fails when `app.state` imports a view or a UI toolkit, `UiWithoutStore` when a file of the views imports `AppState` or `AppStore`, and `StateInCommonMain` when a file of `app.state` is outside `commonMain`.

## Rules behind app state

`app.state.AppStore` turns commands into state changes. The workspace and agent rules it applies are plain functions over immutable values in `commonMain`, each with its own tests, and the store calls them and stores the result. For example, `app.agent.AgentRecords` keeps a terminal's program status records (OSC 7501) by the rules in libghostty-vt's `terminal.h`, and `state/Workspaces.kt` decides which workspace becomes active after a step or a removal. When the store needs a new rule, add it this way rather than as a private method of the store.

Values that only combine state for display, such as `shownTabs` and `workspaceName`, are extension functions of `AppState` in files per area (`state/AgentGroups.kt`, `state/TabNames.kt`), so that the tab bar and the state lenses get read the same answer; lookups they need on every call, such as `workerTabs`, stay cached members of `AppState`. Dialogs and popups that show over the window sit together in `AppState.overlays`.

A command whose effect lies outside the state is run by what owns the effect, and the store leaves the state as it is: `action.run` starts one of the user's actions in the app's lenses (`Main.kt` hands it to `LensActions`), which then show and take away the action's question with `action.question.show` and `action.question.hide`.

## Closing

Closing follows the same split: `state/CloseRequest.kt` decides whether a tab closes at once or asks first, and `state/Workspaces.kt` gives the state after a tab, a workspace or a terminal goes. The store keeps only the order of effects that need the host, such as saving the layout before it sets `quitting` and closes the terminals, and sending a confirmed paste.
