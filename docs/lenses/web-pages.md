# Web pages

A panel or side lens with `"permissions": { "webview": true }` in its manifest can show a web page with `ui.webview`, such as the preview of a dev server next to the terminal that runs it:

```js
render() {
  return ui.panel({
    header: [ui.fill(), ui.switch("dark", dark, { onClick: () => { dark = !dark; } })],
    body: ui.webview("preview", { url: "http://localhost:5173", colorScheme: dark ? "dark" : "light" }),
  });
}
```

- **`url`** is loaded when it differs from the one the lens gave last time, so a link followed in the page stays while the lens renders again with the same `url`. Only `http` and `https` pages open, on any host. Without a `url` the page stays blank.
- **`colorScheme`**, `"light"` or `"dark"`, is what the page's CSS sees as `prefers-color-scheme`; without it the page follows the window. A page without its own dark styles stays light.
- **The page is kept** while the tree holds a web view with the same `id`, and ends when the tree no longer holds it, as when the side lens is hidden. A tree holds at most two web views. Popups and the footer show none.
- **What a page may do:** it cannot download files, use the camera or microphone, or open other windows; a link meant for a new window opens in the same view. Cookies and local storage are kept in a store of Nikol's own, shared by every lens's web views and separate from Safari's.
- **Keys** go to the page while it has the focus; Nikol's shortcuts still work, and a click on the terminal takes the focus back. Safari's Develop menu can open the Web Inspector on the page.

The page is drawn by the system over Nikol's window, so it is meant for a quick look; for real work in a page, open it in a browser.
