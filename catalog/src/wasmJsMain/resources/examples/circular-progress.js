import { ui, register } from "nikol";

let value = 30;

register({
  event(name, payload) {
    if (name === "change" && payload.id === "value") value = payload.value;
  },
  render() {
    return ui.column([
      ui.row([
        ui.circularProgress(value / 100),
        ui.circularProgress(value / 100, { size: 24, color: "status.done" }),
        ui.circularProgress(value / 100, { size: 40, stroke: 0.3, color: "status.blocked" }),
      ], { gap: 12, align: "center" }),
      ui.slider("value", value, { min: 0, max: 100 }),
    ], { gap: 12 });
  },
});
