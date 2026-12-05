import { ui, register } from "nikol";

const items = [
  { id: "name", label: "Name" },
  { id: "date", label: "Date modified" },
  { id: "size", label: "Size" },
];
const files = [
  { name: "notes.md", date: 3, size: 12 },
  { name: "build.gradle.kts", date: 1, size: 40 },
  { name: "main.js", date: 2, size: 8 },
];
let sort = "name";

register({
  event(name, payload) {
    if (name === "select" && payload.id === "sort") sort = payload.item;
  },
  render() {
    const sorted = [...files].sort((a, b) =>
      sort === "name" ? a.name.localeCompare(b.name) : sort === "date" ? b.date - a.date : b.size - a.size,
    );
    return ui.column([
      ui.row([ui.text("Sort by"), ui.fill(), ui.select("sort", sort, items)], { align: "center" }),
      ...sorted.map((f) => ui.item(f.name, { note: `${f.size} KB` })),
    ], { gap: 8 });
  },
});
