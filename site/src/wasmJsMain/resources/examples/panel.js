import { ui, register } from "nikol";

let count = 0;

register({
  render() {
    return ui.panel({
      header: [
        ui.badge(String(count), { filled: true, color: "status.inProgress" }),
        ui.button("add", [ui.icon("plus")], { tooltip: "Add one", onClick: () => { count += 1; } }),
        ui.button("clear", [ui.icon("reload")], { tooltip: "Clear", onClick: () => { count = 0; } }),
      ],
      body: ui.column([
        ui.text("The header sits in the title row, beside the lens's name."),
        ui.text(`Added ${count} times`, { style: "dim" }),
      ], { gap: 8 }),
    });
  },
});
