// Safari 27.2 draws nothing when requestAnimationFrame calls skiko's callback itself, with no error; called through a function of the page's own, it draws.
// Passing one function several times is not the cause: Safari 27.2 runs a plain function as often as it is requested.
// Keep this until a WebKit release draws the catalog without it: removing it leaves the preview white there with nothing in the console.
(() => {
  const request = window.requestAnimationFrame.bind(window);
  window.requestAnimationFrame = (callback) => request((time) => callback(time));
})();
