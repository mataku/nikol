import { ui, register } from "nikol";

const colors = ["dim", "status.pending", "status.inProgress", "status.blocked", "status.done", "status.error"];

register({
  render() {
    return ui.column([
      ui.text("Outlined", { style: "label" }),
      ...colors.map((color) => ui.row([ui.badge(color.replace("status.", ""), { color })])),
      ui.text("Filled", { style: "label" }),
      ...colors.map((color) => ui.row([ui.badge(color.replace("status.", ""), { color, filled: true })])),
    ], { gap: 6 });
  },
});
