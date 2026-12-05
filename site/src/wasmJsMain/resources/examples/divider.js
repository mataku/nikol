import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.text("Above the line"),
      ui.divider(),
      ui.text("Below the line"),
      ui.divider(),
      ui.text("And below another", { style: "dim" }),
    ], { gap: 8 });
  },
});
