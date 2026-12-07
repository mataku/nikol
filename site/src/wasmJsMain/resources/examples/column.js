import { ui, register } from "nikol";

let gap = 8;
let fruits = ["Apple", "Banana", "Cherry"];

register({
  event(name, payload) {
    if (name === "change" && payload.id === "gap") gap = payload.value;
    // Drag a fruit into another place: Nikol sends where it went, and the lens puts its list in that order.
    if (name === "reorder") {
      const moved = payload.id;
      const rest = fruits.filter((fruit) => fruit !== moved);
      const at = payload.before === null ? rest.length : rest.indexOf(payload.before);
      fruits = [...rest.slice(0, at), moved, ...rest.slice(at)];
    }
  },
  render() {
    return ui.column([
      ui.slider("gap", gap, { min: 0, max: 32, step: 4 }),
      ui.text(`gap: ${gap}`, { style: "dim" }),
      ui.column(
        [ui.text("First"), ui.text("Second"), ui.text("Third")],
        { gap, padding: 12 },
      ),
      ui.column([ui.badge("start")], { align: "start" }),
      ui.column([ui.badge("center")], { align: "center" }),
      ui.column([ui.badge("end")], { align: "end" }),
      ui.text("Drag to reorder", { style: "label" }),
      ui.column(
        fruits.map((fruit) => ui.column([ui.card([ui.text(fruit)], { padding: 8 })], { id: fruit, reorder: "fruits" })),
        { gap: 4 },
      ),
    ], { gap: 12 });
  },
});
