import { ui, register } from "nikol";

const tall = ui.column([ui.text("Two"), ui.text("lines")]);

register({
  render() {
    return ui.column([
      ui.text("align: top", { style: "label" }),
      ui.row([tall, ui.badge("top")], { gap: 8 }),
      ui.text("align: center", { style: "label" }),
      ui.row([tall, ui.badge("center")], { gap: 8, align: "center" }),
      ui.text("align: bottom", { style: "label" }),
      ui.row([tall, ui.badge("bottom")], { gap: 8, align: "bottom" }),
      ui.text("height: 40", { style: "label" }),
      ui.row([ui.dot("status.done"), ui.text("Centred in 40 dp")], { gap: 8, height: 40 }),
    ], { gap: 8 });
  },
});
