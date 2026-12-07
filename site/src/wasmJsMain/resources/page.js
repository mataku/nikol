// The page around the preview: the list of examples, the one shown, its code and its link to the guide.
(async () => {
  const GUIDE = "../guide/";
  const element = (tag, attributes = {}, text) => {
    const node = document.createElement(tag);
    for (const [name, value] of Object.entries(attributes)) node.setAttribute(name, value);
    if (text !== undefined) node.textContent = text;
    return node;
  };

  const examples = await (await fetch("examples/index.json")).json();
  const byId = new Map(examples.map((example) => [example.id, example]));

  const nav = document.getElementById("nav");
  const groups = [...new Set(examples.map((example) => example.group))];
  const picker = element("select", { id: "picker", "aria-label": "Component" });
  for (const group of groups) {
    const options = element("optgroup", { label: group });
    for (const example of examples.filter((e) => e.group === group)) {
      options.append(element("option", { value: example.id }, example.title));
    }
    picker.append(options);
  }
  picker.addEventListener("change", () => { location.hash = picker.value; });
  nav.append(picker);
  for (const group of groups) {
    nav.append(element("h2", {}, group));
    const list = element("ul");
    for (const example of examples.filter((e) => e.group === group)) {
      const item = element("li");
      item.append(element("a", { href: `#${example.id}`, "data-id": example.id }, example.title));
      list.append(item);
    }
    nav.append(list);
  }

  await nikolCatalog.ready;

  // Only ids from the index are shown, so that a link cannot make the page fetch a path of its choosing.
  let latest = 0;
  const show = async () => {
    const turn = ++latest;
    let id = "";
    try {
      id = decodeURIComponent(location.hash.slice(1));
    } catch {
      // A hash that is not valid percent-encoding, such as #%E0, shows the first example rather than an empty page.
    }
    const example = byId.get(id) ?? examples[0];
    for (const link of nav.querySelectorAll("a")) {
      link.toggleAttribute("aria-current", link.dataset.id === example.id);
    }
    picker.value = example.id;
    document.getElementById("title").textContent = example.title;
    document.getElementById("summary").textContent = example.summary;
    document.getElementById("guide").href = `${GUIDE}${example.id === "panel" ? "side.html#the-title-row" : "components.html"}`;
    // A part that needs Nikol itself is listed with why, rather than shown in a picture someone could take for one that runs.
    const runs = example.runs !== false;
    document.querySelector(".example").hidden = !runs;
    const why = document.getElementById("why");
    why.hidden = runs;
    why.textContent = runs ? "" : example.why;
    if (!runs) {
      nikolCatalog.stop();
      document.title = `${example.title} · nikol lens catalog`;
      return;
    }
    const source = await (await fetch(`examples/${example.id}.js`)).text();
    if (turn !== latest) return;
    document.getElementById("code").replaceChildren(nikolHighlight.render(source));
    document.title = `${example.title} · nikol lens catalog`;
    await nikolCatalog.show(example.title, source, example.slot ?? "right");
  };
  window.addEventListener("hashchange", show);
  await show();
})();
