import { ui, register } from "nikol";

// Tree lines beside a row ui.item cannot make, here a folder and its files with a size at the end; rows sit with no gap so that the lines meet.
const row = (rails, branch, name, size) =>
  ui.row([ui.rail(rails, { branch }), ui.text(name, { maxLines: 1 }), ui.text(size, { style: "dim", grow: false })], { gap: 6 });

register({
  render() {
    return ui.column([
      ui.text("docs/lenses", { style: "label" }),
      row([true], true, "basics.md", "12 KB"),
      row([true], false, "components.md", "13 KB"),
      row([false], false, "programs.md", "7 KB"),
    ]);
  },
});
