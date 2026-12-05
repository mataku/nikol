import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.link("nikol on GitHub", "https://github.com/mataku/nikol"),
      ui.text("Only https links open; this one draws as plain text:", { style: "dim" }),
      ui.link("a file link", "file:///etc/hosts"),
    ], { gap: 8 });
  },
});
