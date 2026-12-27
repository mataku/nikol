import { ui, register } from "nikol";

let volume = 40;
let offset = 0;

register({
  render() {
    return ui.column([
      ui.row([ui.text("Volume"), ui.fill(), ui.text(String(volume), { style: "dim", grow: false })]),
      ui.slider("volume", volume, { min: 0, max: 100, step: 5, onChange: (payload) => { volume = payload.value; } }),
      ui.row([ui.text("Offset"), ui.fill(), ui.text(String(offset), { style: "dim", grow: false })]),
      ui.slider("offset", offset, { min: -10, max: 10, onChange: (payload) => { offset = payload.value; } }),
    ], { gap: 8 });
  },
});
