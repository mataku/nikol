import assert from "node:assert/strict";
import { test } from "node:test";

import { find, load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { partsOf, shownAround, step } = (await load(MAIN)).module;

const project = (id, title, extra = {}) => ({ id, title, description: "", done: false, workspace: null, ...extra });
const state = { projects: [project("a", "Auth"), project("b", "Bump gems", { done: true }), project("c", "Ruby 4.1", { workspace: 7, description: "Upgrade" })] };

const key = (name, extra = {}) => ["key", { key: name, shift: false, cmd: false, alt: false, ctrl: false, ...extra }];
const CLOSE = ["run", "lens.popup.close", {}];

test("projects in progress come first, and a part with none is left out", () => {
  assert.deepEqual(partsOf(state.projects).map((part) => [part.title, part.projects.map((one) => one.title)]), [["In Progress", ["Auth", "Ruby 4.1"]], ["Done", ["Bump gems"]]]);
  assert.deepEqual(partsOf([]), []);
});

test("the arrows go round the ends", () => {
  assert.equal(step(["a", "b"], "b", 1), "a");
  assert.equal(step(["a", "b"], "a", -1), "b");
  assert.equal(step(["a", "b"], null, 1), "a");
  assert.equal(step([], null, 1), null);
});

test("Enter opens the first project before an arrow is pressed, and the popup closes", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(state);
  event(...key("enter"));
  assert.deepEqual(calls, [["run", "project.open", { id: "a" }], CLOSE]);
});

test("the arrows follow the order shown", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(state);
  event(...key("down"));
  const moved = event(...key("down"));
  assert.equal(find(moved, "open:b").selected, true);
  event(...key("e"));
  assert.deepEqual(calls, [["run", "project.form.open", { id: "b" }], CLOSE]);
});

test("marking a project done keeps the popup open and the cursor on it", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(state);
  event(...key("d"));
  const after = { projects: state.projects.map((one) => (one.id === "a" ? { ...one, done: true } : one)) };
  assert.equal(find(render(after), "open:a").selected, true);
  event(...key("d"));
  assert.deepEqual(calls, [["run", "project.done.set", { id: "a", done: true }], ["run", "project.done.set", { id: "a", done: false }]]);
});

test("a click acts on the project it names", async () => {
  const { calls, logs, render, event } = await load(MAIN, { place: "popup" });
  render(state);
  event("click", { id: "open:c" });
  const marked = event("click", { id: "done:b" });
  assert.equal(find(marked, "open:b").selected, true);
  event("click", { id: "edit:a" });
  event("click", { id: "new" });
  assert.deepEqual(calls, [
    ["run", "project.open", { id: "c" }],
    CLOSE,
    ["run", "project.done.set", { id: "b", done: false }],
    ["run", "project.form.open", { id: "a" }],
    CLOSE,
    ["run", "project.form.open", {}],
    CLOSE,
  ]);
  assert.deepEqual(logs, []);
});

test("without projects the list says so, and only New does something", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  const empty = render({ projects: [] });
  event(...key("enter"));
  event(...key("n"));
  assert.deepEqual(calls, [["run", "project.form.open", {}], CLOSE]);
  assert.ok(JSON.stringify(empty).includes("No projects yet"));
});

test("a key with a modifier is left alone", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(state);
  event(...key("d", { cmd: true }));
  assert.deepEqual(calls, []);
});

test("a long list draws the rows around the selected one", () => {
  const many = Array.from({ length: 250 }, (_, i) => project(`p${i}`, `Project ${i}`));
  const ends = (id) => {
    const { shown, hidden } = shownAround(many, id);
    return [shown[0].id, shown.at(-1).id, hidden];
  };
  assert.deepEqual(ends("p0"), ["p0", "p99", 150]);
  assert.deepEqual(ends("p120"), ["p70", "p169", 150]);
  assert.deepEqual(ends("p249"), ["p150", "p249", 150]);
  assert.equal(shownAround(state.projects, "a").hidden, 0);
});
