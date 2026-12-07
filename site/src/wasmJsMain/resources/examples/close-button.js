import { ui, register } from "nikol";

const all = ["build.log", "notes.md", "plan.md"];
let open = [...all];

register({
  event(name, payload) {
    if (name === "click" && payload.id === "reset") open = [...all];
    else if (name === "click") open = open.filter((file) => file !== payload.id);
  },
  render() {
    return ui.column([
      ...open.map((file) => ui.row([ui.text(file), ui.fill(), ui.closeButton(file, { tooltip: `Close ${file}` })], { align: "center" })),
      open.length === 0 ? ui.button("reset", [ui.text("Open them again")]) : ui.text("Larger, in another color", { style: "label" }),
      ...(open.length === 0 ? [] : [ui.row([ui.closeButton("larger", { size: 24, color: "status.error" })])]),
    ], { gap: 8 });
  },
});
