import { ui, register } from "nikol";

let gap = 8;
let fruits = ["Apple", "Banana", "Cherry"];

// Drag a fruit into another place: Nikol says where it went, and the lens puts its list in that order.
const reordered = ({ id, before }) => {
  const rest = fruits.filter((fruit) => fruit !== id);
  const at = before === null ? rest.length : rest.indexOf(before);
  fruits = [...rest.slice(0, at), id, ...rest.slice(at)];
};

register({
  render() {
    return ui.column([
      ui.slider("gap", gap, { min: 0, max: 32, step: 4, onChange: (payload) => { gap = payload.value; } }),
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
        fruits.map((fruit) => ui.column([ui.card([ui.text(fruit)], { padding: 8 })], { id: fruit, reorder: "fruits", onReorder: reordered })),
        { gap: 4 },
      ),
    ], { gap: 12 });
  },
});
