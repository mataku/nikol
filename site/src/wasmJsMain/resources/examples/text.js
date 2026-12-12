import { ui, register } from "nikol";

register({
  render() {
    return ui.column([
      ui.text("heading", { style: "heading" }),
      ui.text("body, the default style"),
      ui.text("dim", { style: "dim" }),
      ui.text("LABEL", { style: "label" }),
      ui.text("note, as the message under an agent's name", { style: "note" }),
      ui.text("bold, in status.done", { bold: true, color: "status.done" }),
      ui.text("opacity 0.5", { opacity: 0.5 }),
      ui.text("fontSize: 18", { fontSize: 18 }),
      ui.text("A long line that is cut at one line ends in an ellipsis", { maxLines: 1 }),
      ui.row([ui.text("width: 80 cuts this text", { width: 80, maxLines: 1 }), ui.text("end", { align: "end" })]),
    ], { gap: 6 });
  },
});
