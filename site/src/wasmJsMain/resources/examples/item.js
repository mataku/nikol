import { ui, register } from "nikol";

// A workspace with three tabs, the second with a worker under it, and a plan inside a selected button, whose dots are ringed with its fill.
register({
  render() {
    return ui.column([
      ui.item("nikol", { dot: "status.inProgress", size: 10, down: false }),
      ui.item("Claude Code", { note: "editing LensPanelView.kt", dot: "status.inProgress", rails: [false], branch: true, down: true }),
      ui.item("Codex", { note: "waiting for approval", dot: "status.blocked", rails: [false], up: true, down: true }),
      ui.item("worker: tests", { note: "done", dot: "status.done", rails: [false, true], branch: true }),
      ui.item("zsh", { dot: "dim", filled: false, rails: [false], up: true }),
      ui.button("plan", [
        ui.item("Read the plan", { dot: "status.done", size: 10, down: true }),
        ui.item("Draw it", { dot: "status.pending", size: 10, filled: false, up: true }),
      ], { selected: true }),
    ]);
  },
});
