import { ui, register } from "nikol";

let gap = 8;

register({
  event(name, payload) {
    if (name === "change" && payload.id === "gap") gap = payload.value;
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
    ], { gap: 12 });
  },
});
