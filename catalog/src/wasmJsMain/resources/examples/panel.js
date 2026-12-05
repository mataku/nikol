import { ui, register } from "nikol";

let count = 0;

register({
  event(name, payload) {
    if (name === "click" && payload.id === "add") count += 1;
    if (name === "click" && payload.id === "clear") count = 0;
  },
  render() {
    return ui.panel({
      header: [
        ui.badge(String(count), { filled: true, color: "status.inProgress" }),
        ui.button("add", [ui.icon("plus")], { tooltip: "Add one" }),
        ui.button("clear", [ui.icon("reload")], { tooltip: "Clear" }),
      ],
      body: ui.column([
        ui.text("The header sits in the title row, beside the lens's name."),
        ui.text(`Added ${count} times`, { style: "dim" }),
      ], { gap: 8 }),
    });
  },
});
