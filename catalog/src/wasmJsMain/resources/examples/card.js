import { ui, register } from "nikol";

let notify = true;

register({
  event(name, payload) {
    if (name === "click" && payload.id === "notify") notify = !notify;
  },
  render() {
    return ui.column([
      ui.card([
        ui.text("Notifications", { style: "label" }),
        ui.row([ui.text("Notify when an agent waits"), ui.fill(), ui.switch("notify", notify)], { align: "center" }),
      ], { gap: 8 }),
      ui.card([
        ui.item("Build", { note: "passed 2m ago", dot: "status.done" }),
        ui.item("Deploy", { note: "waiting for approval", dot: "status.blocked" }),
      ], { padding: 8 }),
    ], { gap: 12 });
  },
});
