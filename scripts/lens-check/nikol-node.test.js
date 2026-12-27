import assert from "node:assert/strict";
import { test } from "node:test";

import { load } from "../../examples/lenses/nikol-node.js";

const COUNTER = new URL("./fixtures/counter/main.js", import.meta.url);

test("what a lens writes stays out of the data a test gave it, so that tests can share one object", async () => {
  const given = { "count.txt": "3" };
  const first = await load(COUNTER, { data: given });
  first.render({});
  first.event("click", { id: "add" });
  assert.deepEqual(first.data, { "count.txt": "4" });
  assert.deepEqual(given, { "count.txt": "3" });

  const second = await load(COUNTER, { data: given });
  assert.deepEqual(second.render({}).children, [{ type: "text", text: "3" }]);
});

test("the data one load left is what the next load starts with when a test passes it on", async () => {
  const first = await load(COUNTER);
  first.render({});
  first.event("click", { id: "add" });
  const second = await load(COUNTER, { data: first.data });
  assert.deepEqual(second.render({}).children, [{ type: "text", text: "1" }]);
});
