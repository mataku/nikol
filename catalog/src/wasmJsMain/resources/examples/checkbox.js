import { ui, register } from "nikol";

const tasks = [
  { id: "tests", label: "Run the tests", done: true },
  { id: "review", label: "Ask for a review", done: false },
  { id: "notes", label: "Write the release notes", done: false },
];

register({
  event(name, payload) {
    const task = tasks.find((t) => t.id === payload.id);
    if (name === "click" && task) task.done = !task.done;
  },
  render() {
    const done = tasks.filter((t) => t.done).length;
    return ui.column([
      ...tasks.map((t) => ui.checkbox(t.id, t.done, t.label)),
      ui.text(`${done} of ${tasks.length} done`, { style: "dim" }),
    ], { gap: 8 });
  },
});
