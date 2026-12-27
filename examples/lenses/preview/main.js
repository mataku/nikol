/// <reference path="../nikol.d.ts" />
// @ts-check
// A web page beside the terminal: pick a dev server in the title row, and show it light or dark.
const pages = [
  { id: "vite", label: ":5173", url: "http://localhost:5173" },
  { id: "next", label: ":3000", url: "http://localhost:3000" },
];
var current = pages[0];
var dark = false;

nikol.register({
  render() {
    const { ui } = nikol;
    return ui.panel({
      header: [
        ui.fill(),
        ...pages.map((p) => ui.button(p.id, [ui.text(p.label, { style: p === current ? "body" : "dim", grow: false })], { selected: p === current, onClick: () => (current = p) })),
        ui.text("Dark", { style: "dim", grow: false }),
        ui.switch("dark", dark, { onClick: () => (dark = !dark) }),
      ],
      body: ui.webview("preview", { url: current.url, colorScheme: dark ? "dark" : "light" }),
    });
  },
});
