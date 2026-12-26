import assert from "node:assert/strict";
import { test } from "node:test";
import { createProjects, partsOf, shownAround, step } from "./main.js";

const project = (id, title, extra = {}) => ({ id, title, description: "", done: false, workspace: null, ...extra });
const state = { projects: [project("a", "Auth"), project("b", "Bump gems", { done: true }), project("c", "Ruby 4.1", { workspace: 7, description: "Upgrade" })] };

function lens() {
  const ran = [];
  const part = (type) => (...args) => ({ type, args });
  const ui = new Proxy({}, { get: (_, type) => part(type) });
  return { ran, ...createProjects({ ui, run: (name, args) => ran.push([name, args]), popup: { close: () => ran.push(["close"]) } }) };
}

const key = (name, extra = {}) => ["key", { key: name, shift: false, cmd: false, alt: false, ctrl: false, ...extra }];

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

test("Enter opens the first project before an arrow is pressed, and the popup closes", () => {
  const { ran, event } = lens();
  event(...key("enter"), state);
  assert.deepEqual(ran, [["project.open", { id: "a" }], ["close"]]);
});

test("the arrows follow the order shown", () => {
  const { ran, event } = lens();
  event(...key("down"), state);
  event(...key("down"), state);
  event(...key("e"), state);
  assert.deepEqual(ran, [["project.form.open", { id: "b" }], ["close"]]);
});

test("marking a project done keeps the popup open and the cursor on it", () => {
  const { ran, event } = lens();
  event(...key("d"), state);
  const after = { projects: state.projects.map((one) => (one.id === "a" ? { ...one, done: true } : one)) };
  event(...key("d"), after);
  assert.deepEqual(ran, [["project.done.set", { id: "a", done: true }], ["project.done.set", { id: "a", done: false }]]);
});

test("a click acts on the project it names", () => {
  const { ran, event } = lens();
  event("click", { id: "open:c" }, state);
  event("click", { id: "done:b" }, state);
  event("click", { id: "new" }, state);
  assert.deepEqual(ran, [["project.open", { id: "c" }], ["close"], ["project.done.set", { id: "b", done: false }], ["project.form.open", {}], ["close"]]);
});

test("without projects the list says so, and only New does something", () => {
  const { ran, event, render } = lens();
  event(...key("enter"), { projects: [] });
  event(...key("n"), { projects: [] });
  assert.deepEqual(ran, [["project.form.open", {}], ["close"]]);
  assert.ok(JSON.stringify(render({ projects: [] })).includes("No projects yet"));
});

test("a key with a modifier is left alone", () => {
  const { ran, event } = lens();
  event(...key("d", { cmd: true }), state);
  assert.deepEqual(ran, []);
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
