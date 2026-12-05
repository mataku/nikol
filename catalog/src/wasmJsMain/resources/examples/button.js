import { ui, register } from "nikol";

const views = ["Inbox", "Today", "Done"];
let selected = "Inbox";
let clicks = 0;

register({
  event(name, payload) {
    if (name === "click" && views.includes(payload.id)) selected = payload.id;
    if (name === "click" && payload.id === "count") clicks += 1;
  },
  render() {
    return ui.column([
      ui.button("count", [ui.text(`Clicked ${clicks} times`)]),
      ui.text("Selected buttons joined into one block", { style: "label" }),
      ui.column(
        views.map((view, i) =>
          ui.button(view, [ui.text(view)], {
            selected: view === selected,
            joinAbove: i > 0 && views[i - 1] === selected && view === selected,
            joinBelow: i < views.length - 1 && views[i + 1] === selected && view === selected,
          }),
        ),
      ),
    ], { gap: 8 });
  },
});
