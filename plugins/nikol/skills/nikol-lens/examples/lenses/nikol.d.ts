// Types of the API Nikol gives a lens or an action, for an editor and for `tsc`; the guide in docs/lenses/ says what each part does.
// Copy this file into your lenses folder, beside the lenses, and start a lens's main.js with:
//   /// <reference path="../nikol.d.ts" />
//   // @ts-check
// It is written by hand: when it and the guide differ, the guide is right.

declare namespace Nikol {
  /** A name of the theme, such as `dim` or `status.done`; an unknown name draws as `fg`. */
  type Color = "fg" | "dim" | "status.pending" | "status.inProgress" | "status.blocked" | "status.done" | "status.error" | (string & {});

  /** What `ui` functions return and `render` gives back: plain data, read by Nikol. */
  interface Part {
    type: string;
    [option: string]: unknown;
  }

  /** A function written on a part, which runs when the user does that to the part. */
  type On<Payload> = (payload: Payload, state: State) => void;

  interface Clicked {
    id: string;
  }
  /** `item` is the id of the item chosen; `id` the id of the part that holds it. */
  interface ItemChosen {
    id: string;
    item: string;
  }
  interface TextChanged {
    id: string;
    text: string;
  }
  interface ValueChanged {
    id: string;
    value: number;
  }
  /** `before` is the id of the column the dragged one now sits before, or `null` at the end. */
  interface Reordered {
    id: string;
    before: string | null;
  }

  interface Padding {
    padding?: number;
    paddingX?: number;
    paddingY?: number;
    paddingLeft?: number;
    paddingRight?: number;
  }
  interface ColumnOptions extends Padding {
    gap?: number;
    grow?: number;
    align?: "start" | "center" | "end";
    /** With `reorder`, the id `onReorder` and other columns' `before` name this column by. */
    id?: string;
    /** A group name: columns of one group can be dragged into another order. */
    reorder?: string;
    onReorder?: On<Reordered>;
  }
  interface RowOptions extends Padding {
    gap?: number;
    height?: number;
    align?: "top" | "center" | "bottom";
  }
  interface TextOptions {
    style?: "body" | "heading" | "dim" | "label" | "note";
    maxLines?: number;
    color?: Color;
    opacity?: number;
    bold?: boolean;
    width?: number;
    align?: "start" | "end";
    grow?: boolean;
    fontSize?: number;
    lineHeight?: number;
  }
  interface DotOptions {
    size?: number;
    filled?: boolean;
  }
  interface Segment {
    color: Color;
    share: number;
  }
  interface ItemOptions {
    note?: string;
    dot?: Color;
    size?: number;
    filled?: boolean;
    titleColor?: Color;
    maxLines?: number;
    noteMaxLines?: number;
    fontSize?: number;
    noteFontSize?: number;
    lineHeight?: number;
    padding?: number;
    rails?: boolean[];
    branch?: boolean;
    up?: boolean;
    down?: boolean;
  }
  interface ScrollOptions {
    orientation?: "vertical" | "horizontal";
    gap?: number;
    /** The id of a button inside to scroll into view. */
    reveal?: string;
    grow?: number;
  }
  /** An item of a menu; `onClick` runs when it is chosen. */
  interface MenuItem {
    id: string;
    label: string;
    onClick?: On<ItemChosen>;
  }
  interface CheckedMenuItem extends MenuItem {
    checked?: boolean;
  }
  interface ButtonOptions {
    selected?: boolean;
    tooltip?: string;
    /** Opens on a right click, in a panel, side or sidebar lens. */
    menu?: MenuItem[];
    joinAbove?: boolean;
    joinBelow?: boolean;
    onClick?: On<Clicked>;
  }
  interface MenuButtonOptions {
    items?: CheckedMenuItem[];
    tooltip?: string;
  }
  interface CloseButtonOptions {
    size?: number;
    color?: Color;
    tooltip?: string;
    onClick?: On<Clicked>;
  }
  interface IconOptions {
    size?: number;
    color?: Color;
    opacity?: number;
  }
  interface SpinnerOptions {
    size?: number;
    color?: Color;
    track?: Color;
    stroke?: number;
  }
  interface AgeOptions {
    color?: Color;
    fontSize?: number;
  }
  interface DividerOptions {
    orientation?: "horizontal" | "vertical";
  }
  interface HeaderButtonOptions {
    icon?: string;
    label?: string;
    fontSize?: number;
    tooltip?: string;
  }
  interface PanelOptions {
    header?: Part[];
    body?: Part | null;
    paddingX?: number;
    paddingLeft?: number;
    paddingRight?: number;
    showTitle?: boolean;
  }
  interface DisclosureOptions {
    padding?: number;
    onClick?: On<Clicked>;
  }
  interface TextFieldOptions {
    placeholder?: string;
    fontSize?: number;
    /** In a popup, after each change of the text. */
    onChange?: On<TextChanged>;
    /** In the sidebar, on Return or a click elsewhere. A popup's Return is a `"key"` event of the lens. */
    onSubmit?: On<TextChanged>;
    /** In the sidebar, on Escape. */
    onCancel?: On<Clicked>;
  }
  interface WebviewOptions {
    url?: string;
    colorScheme?: "light" | "dark";
  }
  interface Choice {
    id: string;
    label: string;
  }
  interface BadgeOptions {
    color?: Color;
    filled?: boolean;
  }
  interface CardOptions {
    padding?: number;
    gap?: number;
  }
  interface CircularProgressOptions {
    size?: number;
    color?: Color;
    track?: Color;
    stroke?: number;
  }
  interface SliderOptions {
    min?: number;
    max?: number;
    step?: number;
    onChange?: On<ValueChanged>;
  }

  interface Ui {
    column(children: Part[], options?: ColumnOptions): Part;
    row(children: Part[], options?: RowOptions): Part;
    text(text: unknown, options?: TextOptions): Part;
    dot(color: Color, options?: DotOptions): Part;
    progress(segments: Segment[], options?: { gap?: number }): Part;
    rail(rails: boolean[], options?: { branch?: boolean }): Part;
    scroll(children: Part[], options?: ScrollOptions): Part;
    button(id: string, children: Part[], options?: ButtonOptions): Part;
    menuButton(id: string, children: Part[], options?: MenuButtonOptions): Part;
    closeButton(id: string, options?: CloseButtonOptions): Part;
    item(title: unknown, options?: ItemOptions): Part;
    spacer(size: number): Part;
    fill(): Part;
    icon(name: "play" | "stop" | "reload" | "branch" | "plus" | "sort" | (string & {}), options?: IconOptions): Part;
    spinner(options?: SpinnerOptions): Part;
    agentIcon(app: string): Part;
    age(since: number | null, options?: AgeOptions): Part;
    divider(options?: DividerOptions): Part;
    headerButton(id: string, options?: HeaderButtonOptions): Part;
    panel(options: PanelOptions): Part;
    switch(id: string, on: boolean, options?: { onClick?: On<Clicked> }): Part;
    disclosure(id: string, open: boolean, children: Part[], options?: DisclosureOptions): Part;
    textField(id: string, value?: string | null, options?: TextFieldOptions): Part;
    tabs(id: string, selected: string | null, items: Choice[], options?: { onSelect?: On<ItemChosen> }): Part;
    select(id: string, selected: string | null, items: Choice[], options?: { onSelect?: On<ItemChosen> }): Part;
    checkbox(id: string, checked: boolean, label?: string | null, options?: { onClick?: On<Clicked> }): Part;
    badge(text: unknown, options?: BadgeOptions): Part;
    card(children: Part[], options?: CardOptions): Part;
    circularProgress(value: number, options?: CircularProgressOptions): Part;
    slider(id: string, value: number, options?: SliderOptions): Part;
    link(text: string, url: string): Part;
    terminal(id: string): Part;
    webview(id: string, options?: WebviewOptions): Part;
    diff(id: string, text: string): Part;
    markdown(id: string, text: string): Part;
  }

  interface Agent {
    app: string;
    name: string;
    status: "working" | "blocked" | "done" | "error" | "idle";
    unread: boolean;
    message: string;
    since: number | null;
    children: Agent[];
  }
  interface Run {
    id: number;
    role: string | null;
    task: string | null;
    resultPath: string;
    startedAt: number | null;
  }
  interface Tab {
    id: number;
    name: string;
    /** As last reported in the tab, by its shell or any program there; empty until then. */
    directory: string;
    active: boolean;
    session: string | null;
    agents: Agent[];
    group: number | null;
    shown: boolean;
    place: string | null;
    branch: string | null;
    startedBy: number | null;
    idleWorkers: number;
    app: string | null;
    run: Run | null;
    updateRank: number;
  }
  interface Workspace {
    id: number;
    name: string;
    active: boolean;
    project: string | null;
    tabs: Tab[];
  }
  interface Project {
    id: string;
    title: string;
    description: string;
    done: boolean;
    workspace: number | null;
  }
  interface Shortcut {
    command: string;
    description: string;
    key: string | null;
    /** For `lens.popup.toggle`, the lens's folder name; for `action.run`, the action's name. */
    id?: string;
  }
  interface HeaderItem {
    id: string;
    name: string;
    kind: string;
    tooltip: string | null;
  }
  /** Nikol's windows as plain data, passed to `start`, `event`, `render` and every function of a part. */
  interface State {
    workspaces: Workspace[];
    focused: boolean;
    sidebar: { layout: "nested" | "split"; sections: ("projects" | "workspaces")[] };
    workspaceOrder: "manual" | "recent";
    projects: Project[];
    keys: Shortcut[];
    header: { items: HeaderItem[] };
  }

  interface ExecResult {
    id: string;
    command: string;
    params: Record<string, string | null | (string | null)[]> | null;
    code: number | null;
    stdout: string;
    stderr: string;
    truncated: boolean;
    error: "permission-denied" | "invalid-params" | "not-found" | "timeout" | "busy" | "stopped" | "no-directory" | (string & {}) | null;
  }
  interface Key {
    key: string;
    shift: boolean;
    cmd: boolean;
    alt: boolean;
    ctrl: boolean;
  }
  /**
   * What the lens's `event` hears: what comes from no part. What the user does to a part, such as a click,
   * goes to the function written on that part (`onClick`) and never to `event`.
   */
  interface Events {
    key: Key;
    timer: { id: string };
    exec: ExecResult;
    folder: { path: string };
    terminal: { id: string; tty: string };
    open: { props: unknown };
    shown: {};
    hidden: {};
  }
  type EventOf3 = { [Name in keyof Events]: [name: Name, payload: Events[Name], state: State] }[keyof Events];
  type EventOf2 = { [Name in keyof Events]: [name: Name, payload: Events[Name]] }[keyof Events];
  type EventOf1 = { [Name in keyof Events]: [name: Name] }[keyof Events];
  /** Written with as many of `(name, payload, state)` as it uses; `if (name === "key")` tells TypeScript the payload's shape. */
  type EventFunction = ((...args: EventOf3) => void) | ((...args: EventOf2) => void) | ((...args: EventOf1) => void) | (() => void);

  interface Lens {
    /**
     * What `render` reads of the state, as plain data such as `[state.focused, state.keys]`: what it reads there, not what it works out
     * from it, which only `render` itself brings up to date. With it, a new state alone draws again only when this changed, compared
     * by what it holds; `start`, `event` and a function of a part always draw again. `() => null` is a lens that draws nothing of the
     * state. Without it, every new state draws again.
     */
    key?(state: State): unknown;
    start?(state: State): void;
    event?: EventFunction;
    render?(state: State): Part | null | undefined;
  }

  type ChooserItem = string | { id: string | number; title?: string | null; note?: string | null; detail?: string | null; keywords?: string[]; [field: string]: unknown };
  interface ChooserOptions<Item extends ChooserItem> {
    items?: Item[];
    placeholder?: string | null;
    empty?: string;
    limit?: number;
    row?(item: Item, selected: boolean, checked: boolean): Part;
    match?(query: string, item: Item): number | null;
    id?: string | null;
    /** After each change of the text typed, such as to search with a program. */
    onChange?(query: string): void;
  }
  interface Chooser<Item extends ChooserItem> {
    /** Call it from the lens's `event` with every event: it takes the arrows, Page Up, Page Down, Return and, with `multiple`, Tab. */
    event(name: string, payload: unknown): void;
    view(): Part;
    items: Item[];
    readonly query: string;
    readonly selected: Item | null;
    readonly checked: Item[];
  }

  /** The commands a lens may run; some only while it handles what the user did. See api.md. */
  type Command =
    | "workspace.select"
    | "workspace.create"
    | "workspace.next"
    | "workspace.previous"
    | "workspace.close"
    | "workspace.rename"
    | "workspace.move"
    | "tab.select"
    | "tab.create"
    | "tab.close"
    | "tab.move"
    | "lens.popup.toggle"
    | "clipboard.write"
    | "app.shortcuts.toggle"
    | "app.settings.open"
    | "agent.resume"
    | "agent.run.closeIdle"
    | "settings.workspaceOrder.set"
    | "project.open"
    | "project.form.open"
    | "project.done.set"
    | "sidebar.section.move"
    | (string & {});

  type Param = string | number;
  interface Exec {
    /** In a lens: runs a command the manifest names; its result comes as an `"exec"` event. */
    (command: string, params?: Record<string, Param | Param[]> | Param[] | null, options?: { id?: string; timeout?: number; input?: boolean }): void;
    /** In an action: runs a program and waits for it. */
    (argv: string[], options?: { directory?: string | null }): Promise<{ code: number; stdout: string; stderr: string }>;
    stop(id: string): void;
    write(id: string, text: string): void;
  }

  interface FolderEntry {
    name: string;
    modified: number;
    folder: boolean;
  }

  interface Api {
    ui: Ui;
    register(lens: Lens): void;
    /** A list the user filters by typing and chooses from; `onChoose` gets the item chosen by Return or a click. */
    chooser<Item extends ChooserItem = any>(options: ChooserOptions<Item> & { multiple: true; onChoose?(items: Item[]): void }): Chooser<Item>;
    chooser<Item extends ChooserItem = any>(options?: ChooserOptions<Item> & { multiple?: false; onChoose?(item: Item): void }): Chooser<Item>;
    home: string;
    place: "right" | "side" | "footer" | "sidebar" | "header" | "popup";
    readTextFile(path: string): string | null;
    listFolder(path: string): FolderEntry[] | null;
    watchFolder(path: string): void;
    unwatchFolder(path: string): void;
    timer: { after(millis: number, id: string): void };
    run(name: Command, args?: Record<string, unknown>): void;
    exec: Exec;
    data: { read(path: string): string | null; write(path: string, text: string): boolean };
    clipboard: { write(text: string): void };
    notice: { show(text: string): void };
    button: { badge(on: boolean): void };
    dock: { badge(count: number): void };
    popup: { close(): void };
    side: { show(props?: unknown): void; hide(): void };

    /** For an action, not a lens. See https://github.com/mataku/nikol/blob/develop/docs/actions.md. */
    action(definition: { run(): unknown; timeout?: number }): void;
    /** In an action: asks for a text; `null` when the user gave up. In a lens it rejects. */
    input(options?: { value?: string | null; placeholder?: string | null }): Promise<string | null>;
    /** In an action: asks for one of `items`, or with `multiple` for several; `null` when the user gave up. In a lens it rejects. */
    choose<Item extends ChooserItem>(items: Item[], options: { multiple: true; placeholder?: string | null; empty?: string; limit?: number }): Promise<Item[] | null>;
    choose<Item extends ChooserItem>(items: Item[], options?: { multiple?: false; placeholder?: string | null; empty?: string; limit?: number }): Promise<Item | null>;
    /** In an action: the tab that takes input, read anew at each use; every field is `undefined` without one. */
    tab: Readonly<Partial<Tab>>;
  }
}

declare const nikol: Nikol.Api;

declare module "nikol" {
  export const ui: Nikol.Api["ui"];
  export const register: Nikol.Api["register"];
  export const chooser: Nikol.Api["chooser"];
  export const action: Nikol.Api["action"];
  export const input: Nikol.Api["input"];
  export const choose: Nikol.Api["choose"];
  export const tab: Nikol.Api["tab"];
  export const home: Nikol.Api["home"];
  export const place: Nikol.Api["place"];
  export const readTextFile: Nikol.Api["readTextFile"];
  export const listFolder: Nikol.Api["listFolder"];
  export const watchFolder: Nikol.Api["watchFolder"];
  export const unwatchFolder: Nikol.Api["unwatchFolder"];
  export const timer: Nikol.Api["timer"];
  export const run: Nikol.Api["run"];
  export const popup: Nikol.Api["popup"];
  export const side: Nikol.Api["side"];
  export const button: Nikol.Api["button"];
  export const dock: Nikol.Api["dock"];
  export const exec: Nikol.Api["exec"];
  export const data: Nikol.Api["data"];
  export const clipboard: Nikol.Api["clipboard"];
  export const notice: Nikol.Api["notice"];
  const all: Nikol.Api;
  export default all;
}
