import assert from "node:assert/strict";
import { test } from "node:test";

import { load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { buttonsOf } = (await load(MAIN, { place: "header" })).module;

test("every item gets a header button, in the order Nikol lists them", () => {
  const items = [
    { id: "inbox", name: "Inbox", kind: "side" },
    { id: "simulators", name: "Simulators", kind: "side" },
    { id: "scheduler", name: "Scheduler", kind: "scheduler" },
  ];
  assert.deepEqual(
    buttonsOf(items).map((button) => button.id),
    ["inbox", "simulators", "scheduler"],
  );
});

test("a state without items gives no buttons", () => {
  assert.deepEqual(buttonsOf(undefined), []);
});

test("the header is a row of the buttons Nikol lists", async () => {
  const { start } = await load(MAIN, { place: "header" });
  const tree = start({ header: { items: [{ id: "inbox", name: "Inbox", kind: "side", tooltip: null }] } });
  assert.deepEqual(tree, { type: "row", children: [{ type: "headerButton", id: "inbox", fontSize: 12 }], gap: 4 });
});

const itemsOf = (...ids) => ids.map((id) => ({ id, name: id, kind: "side", tooltip: null }));

test("a state with the same items is not drawn again, whatever else changed", async () => {
  const { start, render } = await load(MAIN, { place: "header" });
  const drawn = start({ header: { items: itemsOf("inbox", "scheduler") }, workspaces: [] });
  const renamed = itemsOf("inbox", "scheduler").map((item) => ({ ...item, name: "Other", tooltip: "New" }));
  assert.equal(render({ header: { items: renamed }, workspaces: [{ id: 1, name: "nikol", active: true, tabs: [] }] }), drawn);
});

test("a state with other items is drawn again", async () => {
  const { start, render } = await load(MAIN, { place: "header" });
  const drawn = start({ header: { items: itemsOf("inbox", "scheduler") } });
  const next = render({ header: { items: itemsOf("scheduler") } });
  assert.notEqual(next, drawn);
  assert.deepEqual(next.children.map((button) => button.id), ["scheduler"]);
});
