import { ui, register } from "nikol";

const names = ["play", "stop", "reload", "branch", "plus", "sort"];

register({
  render() {
    return ui.column([
      ...names.map((name) => ui.row([ui.icon(name), ui.text(name)], { gap: 8, align: "center" })),
      ui.text("size, color and opacity", { style: "label" }),
      ui.row([
        ui.icon("play", { size: 20, color: "status.done" }),
        ui.icon("stop", { size: 20, color: "status.error" }),
        ui.icon("reload", { size: 20, opacity: 0.4 }),
      ], { gap: 12, align: "center" }),
    ], { gap: 8 });
  },
});
