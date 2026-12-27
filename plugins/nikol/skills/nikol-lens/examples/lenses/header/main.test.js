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
