import assert from "node:assert/strict";
import { test } from "node:test";

import { find, load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { parseContainers, groupContainers, stepCursor, failureOf, formatPorts } = (await load(MAIN)).module;

const line = (fields) => JSON.stringify(fields);
const PS = [
  line({ ID: "a1", Names: "web", Image: "node:22", State: "running", Status: "Up 2 hours", Ports: "0.0.0.0:3000->3000/tcp, [::]:3000->3000/tcp", Labels: "com.docker.compose.project=shop" }),
  line({ ID: "b2", Names: "db", Image: "postgres:17", State: "exited", Status: "Exited (0) 3 hours ago", Ports: "", Labels: "com.docker.compose.project=shop" }),
  line({ ID: "c3", Names: "redis", Image: "redis:7", State: "running", Status: "Up 5 minutes", Ports: "6379/tcp", Labels: "" }),
].join("\n");

const ps = (stdout) => ({ id: "ps", command: "ps", params: null, code: 0, stdout, stderr: "" });
const ran = (command, params) => ["exec", params === undefined ? { id: command, command, timeout: null } : { id: command, command, timeout: null, params }];
const selected = (tree) => find(tree, "row:a1").selected;

test("each line of docker ps becomes a container with its project", () => {
  const containers = parseContainers(PS + "\nnot json");
  assert.deepEqual(
    containers.map(({ name, active, project, ports }) => ({ name, active, project, ports })),
    [
      { name: "web", active: true, project: "shop", ports: "3000→3000" },
      { name: "db", active: false, project: "shop", ports: "" },
      { name: "redis", active: true, project: null, ports: "" },
    ],
  );
});

test("control characters in docker's output are not shown", () => {
  assert.equal(parseContainers(line({ ID: "x", Names: "a\u001b[31mb", State: "running" }))[0].name, "a [31mb");
});

test("projects come first, running containers first within each", () => {
  const groups = groupContainers(parseContainers(PS));
  assert.deepEqual(
    groups.map((group) => [group.title, group.containers.map((container) => container.name)]),
    [
      ["shop", ["web", "db"]],
      ["standalone", ["redis"]],
    ],
  );
});

test("the cursor wraps around and starts at the first container", () => {
  assert.equal(stepCursor(["a", "b"], null, 1), "a");
  assert.equal(stepCursor(["a", "b"], "b", 1), "a");
  assert.equal(stepCursor(["a", "b"], "a", -1), "b");
  assert.equal(stepCursor([], "a", 1), null);
});

test("a failed docker says why", () => {
  assert.equal(failureOf({ error: "not-found" }), "docker was not found in PATH");
  assert.equal(failureOf({ code: 1, stderr: "Cannot connect to the Docker daemon at unix:///var/run/docker.sock" }), "Docker is not running");
  assert.equal(failureOf({ code: 0, stderr: "" }), null);
});

test("published ports show as host to container", () => {
  assert.equal(formatPorts("127.0.0.1:8080->80/tcp"), "8080→80");
});

test("enter stops a running container and lists them again when it is done", async () => {
  const { calls, start, event } = await load(MAIN, { place: "popup" });
  start();
  assert.equal(selected(event("exec", ps(PS))), true);
  event("key", { key: "enter" });
  assert.deepEqual(calls.at(-1), ran("stop", { id: "a1" }));
  event("exec", { id: "stop", command: "stop", params: { id: "a1" }, code: 0, stdout: "", stderr: "" });
  assert.deepEqual(calls.at(-1), ran("ps"));
});

test("a click on a container selects it, for enter to start", async () => {
  const { calls, logs, start, event } = await load(MAIN, { place: "popup" });
  start();
  event("exec", ps(PS));
  const clicked = event("click", { id: "row:b2" });
  assert.equal(selected(clicked), false);
  assert.equal(find(clicked, "row:b2").selected, true);
  assert.equal(clicked.children[2].children[0].reveal, "row:b2");
  event("key", { key: "enter" });
  assert.deepEqual(calls.at(-1), ran("start", { id: "b2" }));
  assert.deepEqual(logs, []);
});

test("r while docker ps runs lists once more when it ends, not at once", async () => {
  const { calls, start, event } = await load(MAIN, { place: "popup" });
  start();
  event("key", { key: "r" });
  event("key", { key: "r" });
  assert.equal(calls.length, 1);
  event("exec", ps(PS));
  assert.equal(calls.length, 2);
  const listed = event("exec", ps(PS));
  assert.equal(calls.length, 2);
  const titles = listed.children[2].children[0].children.filter((part) => part.type === "row").map((row) => row.children[0].text);
  assert.deepEqual(titles, ["shop", "standalone"]);
});

test("a start or stop that fails says why", async () => {
  const { start, event } = await load(MAIN, { place: "popup" });
  start();
  event("exec", ps(PS));
  event("key", { key: "enter" });
  const failed = event("exec", { id: "stop", command: "stop", params: { id: "a1" }, code: 1, stdout: "", stderr: "Error response from daemon: permission denied" });
  assert.deepEqual(failed.children[2].children[0], { type: "text", text: "Error response from daemon: permission denied", color: "status.blocked" });
});

test("a key the popup does not use keeps the same view", async () => {
  const { start, event } = await load(MAIN, { place: "popup" });
  const before = start();
  assert.deepEqual(event("key", { key: "a" }), before);
});

test("an id that starts with a dash goes to Nikol as a parameter, which Nikol refuses rather than pass as an option", async () => {
  const { calls, start, event } = await load(MAIN, { place: "popup" });
  start();
  event("exec", ps(line({ ID: "--help", Names: "odd", State: "exited" })));
  event("key", { key: "enter" });
  assert.deepEqual(calls.at(-1), ran("start", { id: "--help" }));
});

test("a new state alone is not drawn again, since the popup shows nothing of it", async () => {
  const { start, render, event } = await load(MAIN, { place: "popup" });
  start({ workspaces: [] });
  const listed = event("exec", ps(PS));
  assert.equal(render({ workspaces: [{ id: 1, name: "nikol", active: true, tabs: [] }] }), listed);
});
