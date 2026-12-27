import { ui, register } from "nikol";

const tasks = [
  { id: "tests", label: "Run the tests", done: true },
  { id: "review", label: "Ask for a review", done: false },
  { id: "notes", label: "Write the release notes", done: false },
];

register({
  render() {
    const done = tasks.filter((t) => t.done).length;
    return ui.column([
      ...tasks.map((t) => ui.checkbox(t.id, t.done, t.label, { onClick: () => { t.done = !t.done; } })),
      ui.text(`${done} of ${tasks.length} done`, { style: "dim" }),
    ], { gap: 8 });
  },
});
