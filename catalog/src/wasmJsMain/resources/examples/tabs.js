import { ui, register } from "nikol";

const items = [
  { id: "all", label: "All" },
  { id: "running", label: "Running" },
  { id: "waiting", label: "Waiting" },
];
const agents = [
  { name: "Fix the login form", state: "running" },
  { name: "Write the docs", state: "waiting" },
  { name: "Update the theme", state: "running" },
];
let selected = "all";

register({
  event(name, payload) {
    if (name === "select" && payload.id === "filter") selected = payload.item;
  },
  render() {
    const shown = agents.filter((a) => selected === "all" || a.state === selected);
    return ui.column([
      ui.tabs("filter", selected, items),
      ...shown.map((a) => ui.item(a.name, { dot: a.state === "running" ? "status.inProgress" : "status.blocked", note: a.state })),
    ], { gap: 8 });
  },
});
