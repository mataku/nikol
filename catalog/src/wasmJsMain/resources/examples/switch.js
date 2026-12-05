import { ui, register } from "nikol";

const settings = { wifi: true, bluetooth: false, airdrop: true };

register({
  event(name, payload) {
    if (name === "click" && payload.id in settings) settings[payload.id] = !settings[payload.id];
  },
  render() {
    return ui.column(
      [
        ui.row([ui.text("Wi-Fi"), ui.fill(), ui.switch("wifi", settings.wifi)], { align: "center" }),
        ui.row([ui.text("Bluetooth"), ui.fill(), ui.switch("bluetooth", settings.bluetooth)], { align: "center" }),
        ui.row([ui.text("AirDrop"), ui.fill(), ui.switch("airdrop", settings.airdrop)], { align: "center" }),
      ],
      { gap: 12 },
    );
  },
});
