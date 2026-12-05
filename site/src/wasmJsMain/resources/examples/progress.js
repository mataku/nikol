import { ui, register, timer } from "nikol";

let done = 0;

register({
  start() {
    timer.after(500, "step");
  },
  event(name, payload) {
    if (name === "timer" && payload.id === "step") {
      done = (done + 1) % 11;
      timer.after(500, "step");
    }
  },
  render() {
    return ui.column([
      ui.text(`${done} of 10 done`, { style: "dim" }),
      ui.progress([
        { color: "status.done", share: done },
        { color: "dim", share: 10 - done },
      ]),
      ui.text("gap: 4", { style: "label" }),
      ui.progress([
        { color: "status.done", share: 5 },
        { color: "status.inProgress", share: 2 },
        { color: "status.blocked", share: 1 },
        { color: "dim", share: 2 },
      ], { gap: 4 }),
    ], { gap: 8 });
  },
});
