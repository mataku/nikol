import { ui, register } from "nikol";

const all = ["build.log", "notes.md", "plan.md"];
let open = [...all];

register({
  render() {
    return ui.column([
      ...open.map((file) => ui.row([ui.text(file), ui.fill(), ui.closeButton(file, { tooltip: `Close ${file}`, onClick: () => { open = open.filter((one) => one !== file); } })], { align: "center" })),
      open.length === 0 ? ui.button("reset", [ui.text("Open them again")], { onClick: () => { open = [...all]; } }) : ui.text("Larger, in another color", { style: "label" }),
      ...(open.length === 0 ? [] : [ui.row([ui.closeButton("larger", { size: 24, color: "status.error" })])]),
    ], { gap: 8 });
  },
});
