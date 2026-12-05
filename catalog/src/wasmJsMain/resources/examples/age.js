import { ui, register } from "nikol";

const minute = 60 * 1000;
const started = Date.now();

register({
  render() {
    return ui.column(
      [
        ["Started just now (nothing under a minute)", started],
        ["Edited", started - 5 * minute],
        ["Reviewed", started - 2 * 60 * minute],
        ["Created", started - 3 * 24 * 60 * minute],
      ].map(([label, since]) => ui.row([ui.text(label), ui.fill(), ui.age(since)], { align: "center" })),
      { gap: 8 },
    );
  },
});
