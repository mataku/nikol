import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.row([ui.spinner(), ui.text("Building")], { gap: 8, align: "center" }),
      ui.row([
        ui.spinner({ size: 20, color: "status.done" }),
        ui.spinner({ size: 28, color: "status.blocked", track: "dim" }),
        ui.spinner({ size: 36, stroke: 0.3 }),
      ], { gap: 12, align: "center" }),
    ], { gap: 12 });
  },
});
