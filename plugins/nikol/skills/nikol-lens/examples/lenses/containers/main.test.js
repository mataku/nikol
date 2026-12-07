import assert from "node:assert/strict";
import { test } from "node:test";

const { createContainers, parseContainers, groupContainers, stepCursor, failureOf, formatPorts } = await import("./main.js");

const line = (fields) => JSON.stringify(fields);
const PS = [
  line({ ID: "a1", Names: "web", Image: "node:22", State: "running", Status: "Up 2 hours", Ports: "0.0.0.0:3000->3000/tcp, [::]:3000->3000/tcp", Labels: "com.docker.compose.project=shop" }),
  line({ ID: "b2", Names: "db", Image: "postgres:17", State: "exited", Status: "Exited (0) 3 hours ago", Ports: "", Labels: "com.docker.compose.project=shop" }),
  line({ ID: "c3", Names: "redis", Image: "redis:7", State: "running", Status: "Up 5 minutes", Ports: "6379/tcp", Labels: "" }),
].join("\n");

const element = (type) => (first, options) => ({ type, first, ...options });
function fakeNikol() {
  const runs = [];
  const ui = Object.fromEntries(["column", "row", "text", "dot", "scroll", "spinner", "divider", "spacer"].map((type) => [type, element(type)]));
  ui.button = (id, children, options) => ({ type: "button", id, children, ...options });
  return { runs, ui, exec: (command, params) => runs.push({ command, params }) };
}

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

test("enter stops a running container and lists them again when it is done", () => {
  const nikol = fakeNikol();
  const lens = createContainers(nikol);
  lens.start();
  lens.event("exec", { id: "ps", command: "ps", params: null, code: 0, stdout: PS, stderr: "" });
  assert.equal(lens.model.cursor, "a1");
  lens.event("key", { key: "enter" });
  assert.deepEqual(nikol.runs.at(-1), { command: "stop", params: { id: "a1" } });
  lens.event("exec", { id: "stop", command: "stop", params: { id: "a1" }, code: 0, stdout: "", stderr: "" });
  assert.equal(nikol.runs.at(-1).command, "ps");
});

test("r while docker ps runs lists once more when it ends, not at once", () => {
  const nikol = fakeNikol();
  const lens = createContainers(nikol);
  lens.start();
  lens.event("key", { key: "r" });
  lens.event("key", { key: "r" });
  assert.equal(nikol.runs.length, 1);
  lens.event("exec", { id: "ps", command: "ps", params: null, code: 0, stdout: PS, stderr: "" });
  assert.equal(nikol.runs.length, 2);
  lens.event("exec", { id: "ps", command: "ps", params: null, code: 0, stdout: PS, stderr: "" });
  assert.equal(nikol.runs.length, 2);
  assert.equal(lens.model.groups.length, 2);
});

test("a start or stop that fails says why", () => {
  const nikol = fakeNikol();
  const lens = createContainers(nikol);
  lens.start();
  lens.event("exec", { id: "ps", command: "ps", params: null, code: 0, stdout: PS, stderr: "" });
  lens.event("key", { key: "enter" });
  lens.event("exec", { id: "stop", command: "stop", params: { id: "a1" }, code: 1, stdout: "", stderr: "Error response from daemon: permission denied" });
  assert.equal(lens.model.failure, "Error response from daemon: permission denied");
});

test("a key the popup does not use keeps the same view", () => {
  const lens = createContainers(fakeNikol());
  lens.start();
  const before = lens.render();
  lens.event("key", { key: "a" });
  assert.equal(lens.render(), before);
});

test("an id that starts with a dash goes to Nikol as a parameter, which Nikol refuses rather than pass as an option", () => {
  const nikol = fakeNikol();
  const lens = createContainers(nikol);
  lens.start();
  lens.event("exec", { id: "ps", command: "ps", params: null, code: 0, stdout: line({ ID: "--help", Names: "odd", State: "exited" }), stderr: "" });
  lens.event("key", { key: "enter" });
  assert.deepEqual(nikol.runs.at(-1), { command: "start", params: { id: "--help" } });
});
