import { ui, register } from "nikol";

const settings = { wifi: true, bluetooth: false, airdrop: true };

const flip = ({ id }) => { settings[id] = !settings[id]; };

register({
  render() {
    return ui.column(
      [
        ui.row([ui.text("Wi-Fi"), ui.fill(), ui.switch("wifi", settings.wifi, { onClick: flip })], { align: "center" }),
        ui.row([ui.text("Bluetooth"), ui.fill(), ui.switch("bluetooth", settings.bluetooth, { onClick: flip })], { align: "center" }),
        ui.row([ui.text("AirDrop"), ui.fill(), ui.switch("airdrop", settings.airdrop, { onClick: flip })], { align: "center" }),
      ],
      { gap: 12 },
    );
  },
});
