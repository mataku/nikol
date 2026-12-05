import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.text("ui.spacer(24) between two parts", { style: "label" }),
      ui.row([ui.badge("one"), ui.spacer(24), ui.badge("two")]),
      ui.text("ui.fill() pushes what follows to the right", { style: "label" }),
      ui.row([ui.text("Build", { grow: false }), ui.fill(), ui.badge("passed", { color: "status.done" })], { align: "center" }),
      ui.row([ui.text("Deploy", { grow: false }), ui.fill(), ui.badge("waiting", { color: "status.blocked" })], { align: "center" }),
    ], { gap: 8 });
  },
});
