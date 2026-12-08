import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: { headerButton: (id) => ({ type: "headerButton", id }) } };
const { buttonsOf } = await import("./main.js");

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
