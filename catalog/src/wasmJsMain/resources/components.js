import { ui, register, run, timer } from "nikol";

let wifi = true;
let sync = false;
let volume = 40;
let view = "list";
let sort = "name";
let open = true;
let clicks = 0;
let tick = 0;

register({
  start() {
    timer.after(1000, "tick");
  },
  event(name, payload) {
    if (name === "click" && payload.id === "wifi") wifi = !wifi;
    if (name === "click" && payload.id === "sync") sync = !sync;
    if (name === "click" && payload.id === "more") open = !open;
    if (name === "click" && payload.id === "button") {
      clicks += 1;
      run("tab.create", {});
    }
    if (name === "change" && payload.id === "volume") volume = payload.value;
    if (name === "select" && payload.id === "view") view = payload.item;
    if (name === "select" && payload.id === "sort") sort = payload.item;
    if (name === "timer" && payload.id === "tick") {
      tick = (tick + 1) % 10;
      timer.after(1000, "tick");
    }
  },
  render() {
    return ui.panel({
      header: [ui.badge("beta", { color: "status.inProgress" })],
      body: ui.column(
        [
          ui.row([ui.text("Wi-Fi"), ui.fill(), ui.switch("wifi", wifi)], { align: "center" }),
          ui.checkbox("sync", sync, "Sync on save"),
          ui.row([ui.text("Volume"), ui.fill(), ui.text(String(volume), { style: "dim" })]),
          ui.slider("volume", volume, { min: 0, max: 100, step: 5 }),
          ui.tabs("view", view, [
            { id: "list", label: "List" },
            { id: "grid", label: "Grid" },
            { id: "tree", label: "Tree" },
          ]),
          ui.row([
            ui.text("Sort by"),
            ui.fill(),
            ui.select("sort", sort, [
              { id: "name", label: "Name" },
              { id: "date", label: "Date" },
              { id: "size", label: "Size" },
            ]),
          ], { align: "center" }),
          ui.divider(),
          ui.disclosure("more", open, [ui.text("Progress", { style: "label" })]),
          ...(open
            ? [
                ui.progress([
                  { color: "status.done", share: tick + 1 },
                  { color: "dim", share: 10 - tick - 1 },
                ]),
                ui.row([ui.spinner(), ui.circularProgress((tick + 1) / 10), ui.dot("status.inProgress")], { gap: 8, align: "center" }),
              ]
            : []),
          ui.card([
            ui.item("Build", { note: "passed 2m ago", dot: "status.done" }),
            ui.item("Deploy", { note: "waiting", dot: "status.blocked" }),
          ]),
          ui.button("button", [ui.text(`Clicked ${clicks} times`)]),
        ],
        { gap: 12 },
      ),
    });
  },
});
