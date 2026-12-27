# A list to choose from

`chooser` builds the list most popups are: a text field, the items that match what is typed, a selection the arrows move, and Return or a click to choose. This popup goes to the fruit you choose:

```js
import { register, chooser, popup } from "nikol";

const fruits = chooser({
  placeholder: "Fruit…",
  items: ["apple", "banana", "cherry"],
  onChoose(fruit) {
    console.log("chose", fruit);
    popup.close();
  },
});

register({
  event: (name, payload) => fruits.event(name, payload),
  render() {
    return fruits.view();
  },
});
```

The text typed and a click on a row reach the list by themselves, through the functions of the parts it draws. The arrows and Return are keys, which come to your lens's `event`, so pass every event on to the list.

It is for a popup lens, since it shows a `ui.textField`, and a lens shows one list at a time, since a tree holds one text field. `examples/lenses/tabs` is a whole lens built on it: every open tab, across workspaces, and Return goes to the one selected.

`chooser` draws nothing by itself: it keeps the text and the selection in your lens and returns a tree of `ui.textField`, `ui.scroll` and `ui.button`, the parts every lens has. So what it does not do, your lens can do beside it, and a lens that needs another list altogether can build its own from the same parts, as `examples/lenses/containers` does.

## What it gives

`chooser(options)` returns an object your lens keeps:

| Name | What it is |
|---|---|
| `event(name, payload)` | Call it from your `event` with every event. It takes the keys ↑, ↓, Page Up, Page Down and Return, and with `multiple` Tab, and leaves every other event alone. It returns nothing: what Return chooses comes to `onChoose` |
| `view()` | The tree: the field, a line, and the rows in a `ui.scroll` that keeps the selected row in view. Return it from `render`, alone or inside your own column or row |
| `items` | The items, which you may set at any time, such as when a program has printed them. The selection stays on its item while that item is still shown |
| `query` | The text typed so far |
| `selected` | The item the selection is on, or `null` when nothing matches; for showing more about it beside the list |
| `checked` | With `multiple`, the checked items, in the order you gave the items; an empty array otherwise |

An item is a text, or an object with an `id` (a text or a number) and any of `title`, the row's text, which is the `id` unless given, `note`, a quieter line under it, `detail`, a short text at the row's end, and `keywords`, texts the filter matches besides the title. Your own fields stay on it, and you get the same object back when it is chosen. An item without an `id`, and a second item with an `id` already seen, are left out. A title, a note and a detail show their first 400 characters, and the filter reads the first 400 of the title and the keywords together.

## Options

| Option | What it does | Unless given |
|---|---|---|
| `items` | The items to start with | none |
| `placeholder` | The field's text while it is empty | none |
| `empty` | What shows when nothing matches | `"No matches"` |
| `limit` | How many rows are drawn, 1 to 100. When more match, a line under the rows says how many are left, and typing more brings them up; ↑ and ↓ move among the rows drawn | 50 |
| `multiple` | `true` lets the user check several items and choose them together, as [Choosing several](#choosing-several) says | one item is chosen |
| `row` | `(item, selected, checked) => tree`: what a row holds, in place of the title, note and detail, and with `multiple` in place of the check too. The list wraps it in the `ui.button` that takes the click and shows the selection | the title over the note, the detail at the end |
| `match` | `(query, item) => number or null`: your own ranking, called for each item while the field holds text. Items with the highest number come first, and `null` leaves an item out | the matching below |
| `onChoose` | `(item) => …`: called with the item chosen, by Return or by a click, as you gave it, and not at all when nothing matches; with `multiple`, `(items) => …` with an array, as [Choosing several](#choosing-several) says. It runs while the lens handles that key or click, so it may run what only the user's action may, such as `side.show` | choosing does nothing |
| `onChange` | `(query) => …`: called after each change of the text typed, with the rows already ranked for it, such as to [search with a program](#beside-the-list) | nothing is called |
| `id` | The start of the ids of its field and rows, up to 64 characters, so that they differ from those of your own buttons | `chooser` |

## How it matches

An item matches when its title, or its title followed by its keywords, holds the letters typed in the same order, not necessarily next to each other: `skt` finds `src/app/Main.kt`. Letters next to each other, letters that start a word (after `/`, `-`, `_`, `.`, `:` or a space, and a capital after a small letter) and a match at the very start rank higher, and among equals the shorter title comes first. A word typed in small letters matches capitals too; a word with a capital in it matches only as typed, so `Read` finds `Readme` and not `README`. Words typed with a space between them must each match, in any order; only the first 100 characters typed are read, and of their words the first eight.

With the field empty, every item shows in the order you gave.

## Choosing several

With `multiple: true`, Tab checks the selected row, or takes its check off, and moves down a row, and ⇧Tab does the same and moves up; both stop at the list's ends. Tab with ⌃, ⌥ or ⌘ is left to your lens. A click checks a row too, and chooses nothing, so that a slip of the mouse while checking does not run what the popup is for. Return then calls `onChoose` with every checked item in an array, in the order you gave the items, or with the selected item alone in an array when none is checked, so that one item still takes one key, and takes the checks off, so that a popup that stays open does not give the same items twice:

```js
const containers = chooser({
  placeholder: "Containers…",
  multiple: true,
  onChoose: (chosen) => exec("remove", { names: chosen }),
});

register({
  event(name, payload) {
    if (name === "exec" && payload.id === "list") containers.items = payload.stdout.trim().split("\n");
    containers.event(name, payload);
  },
  render() {
    return containers.view();
  },
});
```

A check stays on its item while typing filters the row out or leaves it past `limit`, and Return gives such an item too; a line under the rows says how many are checked. Setting `items` takes the check off an item whose `id` is no longer among them, and leaves it on one whose `id` still is, so what Return gives is always among the items you hold. A lens that [searches with a program](#beside-the-list) and sets `items` on every search so keeps a check only while the item comes back in the next result, where it may be past `limit`; give such items an `id` that names the thing, such as its path, not its place in the result, or a check would pass to whatever comes at that place next.

Give the items to one program together rather than starting one for each: a lens runs four programs at a time, and a fifth `exec` answers `"busy"`. A [list parameter](programs.md) takes them all:

```json
"remove": { "program": "docker", "args": ["rm", "{names...}"] }
```

Likewise, of the commands that start an agent, such as `agent.resume`, one click or key runs one, so a lens cannot start an agent for each checked item.

To choose with a button of your own instead of Return, read `checked` in that button's `onClick`. Without `multiple`, the list leaves Tab alone, so your lens may take it.

## Beside the list

The keys still pass through your lens's `event`, so it can take those the list does not: here ⌃R reads the items again. Letters alone go to the field, so give your own keys ⌃ or ⌘, as [a popup's keys](popup.md) says.

```js
const repos = chooser({ onChoose: () => popup.close() });
```

```js
event(name, payload) {
  if (name === "key" && payload.key === "r" && payload.ctrl) return exec("list");
  if (name === "exec") repos.items = payload.stdout.trim().split("\n");
  repos.event(name, payload);
}
```

To show more about the selected item, put the list in a row with your own view of `selected`:

```js
render() {
  return ui.row([repos.view(), ui.divider({ orientation: "vertical" }), ui.text(repos.selected ?? "", { width: 300 })]);
}
```

To search with a program instead of filtering a list you hold, give the list an `onChange`, which gets the text after each change, run the program when typing stops, as [Search as you type](popup.md#search-as-you-type) shows, set `items` from what it prints, and pass a `match` that keeps every item, `() => 0`, so that the program's order stands.

## How many items

The items live in your lens, so Nikol sets no limit on them, but each letter typed ranks them all inside one call of the lens, which must answer within half a second. Ten thousand paths of 60 characters take well under a tenth of that for a word or two, and more with every word; for far more, search with a program. Setting `items` ranks them all again, so set them when they change, not on every `render`, which also runs after each letter.
