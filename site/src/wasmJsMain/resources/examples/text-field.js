import { ui, register } from "nikol";

// A popup's search box: each change of the text runs onChange, and the list under it narrows as you type.
const files = ["README.md", "docs/lenses/basics.md", "docs/lenses/components.md", "docs/lenses/programs.md", "examples/lenses/agents/main.js"];
let typed = "";

const changed = (payload) => {
  typed = payload.text;
};

register({
  key: () => null,
  render() {
    const shown = files.filter((file) => file.toLowerCase().includes(typed.toLowerCase()));
    return ui.column([
      ui.textField("query", typed, { placeholder: "Filter files…", onChange: changed }),
      ui.divider(),
      ...(shown.length > 0 ? shown.map((file) => ui.text(file, { maxLines: 1 })) : [ui.text("No file matches", { style: "dim" })]),
    ], { gap: 8, padding: 12 });
  },
});
