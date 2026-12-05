import { ui, register } from "nikol";

const colors = ["status.pending", "status.inProgress", "status.blocked", "status.done", "status.error", "dim"];

register({
  render() {
    return ui.column([
      ...colors.map((color) => ui.row([ui.dot(color), ui.text(color)], { gap: 8, align: "center" })),
      ui.text("size and filled", { style: "label" }),
      ui.row([
        ui.dot("status.done", { size: 4 }),
        ui.dot("status.done", { size: 8 }),
        ui.dot("status.done", { size: 14 }),
        ui.dot("status.done", { size: 14, filled: false }),
      ], { gap: 8, align: "center" }),
    ], { gap: 6 });
  },
});
