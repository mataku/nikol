import { ui, register } from "nikol";

const rows = Array.from({ length: 30 }, (_, i) => ui.item(`Row ${i + 1}`, { dot: i % 3 === 0 ? "status.done" : "dim" }));
const chips = Array.from({ length: 12 }, (_, i) => ui.badge(`chip ${i + 1}`));

register({
  render() {
    return ui.column([
      ui.text("Horizontal (Shift and the wheel, or a trackpad)", { style: "label" }),
      ui.scroll(chips, { orientation: "horizontal", gap: 8 }),
      ui.text("Vertical, sharing the height left", { style: "label" }),
      ui.scroll(rows, { grow: 1 }),
    ], { gap: 8, grow: 1 });
  },
});
