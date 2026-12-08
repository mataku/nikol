import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.text("Above the line"),
      ui.divider(),
      ui.text("Below the line"),
      ui.divider(),
      ui.row([
        ui.text("Left", { grow: false }),
        ui.divider({ orientation: "vertical" }),
        ui.text("Right", { grow: false }),
      ], { gap: 8 }),
    ], { gap: 8 });
  },
});
