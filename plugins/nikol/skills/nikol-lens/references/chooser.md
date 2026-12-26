# A list to choose from

`chooser` builds the list most popups are: a text field, the items that match what is typed, a selection the arrows move, and Return or a click to choose. This popup goes to the fruit you choose:

```js
import { register, chooser, popup } from "nikol";

const fruits = chooser({ placeholder: "Fruit…", items: ["apple", "banana", "cherry"] });

register({
  event(name, payload) {
    const fruit = fruits.event(name, payload);
    if (fruit !== null) {
      console.log("chose", fruit);
      popup.close();
    }
  },
  render() {
    return fruits.view();
  },
});
```

It is for a popup lens, since it shows a `ui.textField`, and a lens shows one list at a time, since a tree holds one text field. `examples/lenses/tabs` is a whole lens built on it: every open tab, across workspaces, and Return goes to the one selected.

`chooser` draws nothing by itself: it keeps the text and the selection in your lens and returns a tree of `ui.textField`, `ui.scroll` and `ui.button`, the parts every lens has. So what it does not do, your lens can do beside it, and a lens that needs another list altogether can build its own from the same parts, as `examples/lenses/containers` does.

## What it gives

`chooser(options)` returns an object your lens keeps:

| Name | What it is |
|---|---|
| `event(name, payload)` | Call it from your `event` with every event. It takes the `"change"` of its own field, the keys ↑, ↓, Page Up, Page Down and Return, and a click on one of its rows, and leaves every other event alone. It returns the item chosen, by Return or by a click, as you gave it, and `null` otherwise |
| `view()` | The tree: the field, a line, and the rows in a `ui.scroll` that keeps the selected row in view. Return it from `render`, alone or inside your own column or row |
| `items` | The items, which you may set at any time, such as when a program has printed them. The selection stays on its item while that item is still shown |
| `query` | The text typed so far |
| `selected` | The item the selection is on, or `null` when nothing matches; for showing more about it beside the list |

An item is a text, or an object with an `id` (a text or a number) and any of `title`, the row's text, which is the `id` unless given, `note`, a quieter line under it, `detail`, a short text at the row's end, and `keywords`, texts the filter matches besides the title. Your own fields stay on it, and you get the same object back when it is chosen. An item without an `id`, and a second item with an `id` already seen, are left out. A title, a note and a detail show their first 400 characters, and the filter reads the first 400 of the title and the keywords together.

## Options

| Option | What it does | Unless given |
|---|---|---|
| `items` | The items to start with | none |
| `placeholder` | The field's text while it is empty | none |
| `empty` | What shows when nothing matches | `"No matches"` |
| `limit` | How many rows are drawn, 1 to 100. When more match, a line under the rows says how many are left, and typing more brings them up; ↑ and ↓ move among the rows drawn | 50 |
| `row` | `(item, selected) => tree`: what a row holds, in place of the title, note and detail. The list wraps it in the `ui.button` that takes the click and shows the selection | the title over the note, the detail at the end |
| `match` | `(query, item) => number or null`: your own ranking, called for each item while the field holds text. Items with the highest number come first, and `null` leaves an item out | the matching below |
| `id` | The start of the ids of its field and rows, up to 64 characters, so that they differ from those of your own buttons | `chooser` |

## How it matches

An item matches when its title, or its title followed by its keywords, holds the letters typed in the same order, not necessarily next to each other: `skt` finds `src/app/Main.kt`. Letters next to each other, letters that start a word (after `/`, `-`, `_`, `.`, `:` or a space, and a capital after a small letter) and a match at the very start rank higher, and among equals the shorter title comes first. A word typed in small letters matches capitals too; a word with a capital in it matches only as typed, so `Read` finds `Readme` and not `README`. Words typed with a space between them must each match, in any order; only the first 100 characters typed are read, and of their words the first eight.

With the field empty, every item shows in the order you gave.

## Beside the list

The events still pass through your lens, so it can take keys the list does not: here ⌃R reads the items again. Letters alone go to the field, so give your own keys ⌃ or ⌘, as [a popup's keys](popup.md) says.

```js
event(name, payload) {
  if (name === "key" && payload.key === "r" && payload.ctrl) return exec("list");
  if (name === "exec") repos.items = payload.stdout.trim().split("\n");
  const repo = repos.event(name, payload);
  if (repo !== null) popup.close();
}
```

To show more about the selected item, put the list in a row with your own view of `selected`:

```js
render() {
  return ui.row([repos.view(), ui.divider({ orientation: "vertical" }), ui.text(repos.selected ?? "", { width: 300 })]);
}
```

To search with a program instead of filtering a list you hold, read `query` after a `"change"`, run the program when typing stops, as [Search as you type](popup.md#search-as-you-type) shows, set `items` from what it prints, and pass a `match` that keeps every item, `() => 0`, so that the program's order stands.

## How many items

The items live in your lens, so Nikol sets no limit on them, but each letter typed ranks them all inside one call of the lens, which must answer within half a second. Ten thousand paths of 60 characters take well under a tenth of that for a word or two, and more with every word; for far more, search with a program. Setting `items` ranks them all again, so set them when they change, not on every `render`, which also runs after each letter.

Tab is left alone, for choosing several items at once, which the list does not do yet.
