import { ui, register } from "nikol";

const orders = [
  { id: "name", label: "Name" },
  { id: "date", label: "Date modified" },
  { id: "size", label: "Size" },
];
const files = [
  { name: "notes.md", date: 3, size: 12 },
  { name: "build.gradle.kts", date: 1, size: 40 },
  { name: "main.js", date: 2, size: 8 },
];
let order = "name";

register({
  event(name, payload) {
    if (name === "menu" && payload.id === "order") order = payload.item;
  },
  render() {
    const sorted = [...files].sort((a, b) =>
      order === "name" ? a.name.localeCompare(b.name) : order === "date" ? b.date - a.date : b.size - a.size,
    );
    const items = orders.map((item) => ({ ...item, checked: item.id === order }));
    return ui.column([
      ui.row([ui.text("Files", { style: "label" }), ui.fill(), ui.menuButton("order", [ui.icon("sort", { size: 24 })], { items, tooltip: "Sort by" })], { align: "center" }),
      ...sorted.map((f) => ui.item(f.name, { note: `${f.size} KB` })),
    ], { gap: 8 });
  },
});
