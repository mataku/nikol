import { ui, register } from "nikol";

let open = true;

register({
  event(name, payload) {
    if (name === "click" && payload.id === "tasks") open = !open;
  },
  render() {
    return ui.column([
      ui.disclosure("tasks", open, [
        ui.text("Tasks", { style: "label" }),
        ui.progress([
          { color: "status.done", share: 3 },
          { color: "status.inProgress", share: 1 },
          { color: "dim", share: 2 },
        ]),
        ui.text("3 done, 1 running, 2 to do", { style: "note" }),
      ], { padding: 4 }),
      ...(open
        ? [
            ui.item("Parse the config", { dot: "status.done" }),
            ui.item("Draw the preview", { dot: "status.inProgress" }),
            ui.item("Write the tests", { dot: "dim" }),
          ]
        : []),
    ], { gap: 8 });
  },
});
