// Lists what the page ships with each license text, from the lists the build copies into acknowledgements/.
(async () => {
  const BASE = "acknowledgements/";
  const element = (tag, text) => {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text;
    return node;
  };
  const read = async (path) => (await fetch(BASE + path)).text();

  const native = await (await fetch(BASE + "native.json")).json();
  const artifacts = await (await fetch(BASE + "artifacts.json")).json();
  const entries = [
    ...artifacts.map((a) => ({
      name: `${a.name ?? a.artifactId} (${a.groupId}:${a.artifactId})`,
      version: a.version,
      url: a.scm?.url,
      licenses: a.spdxLicenses.map((l) => l.name),
      texts: a.spdxLicenses.map((l) => `texts/${l.identifier}.txt`),
    })),
    ...native,
  ];

  const texts = new Map();
  const list = document.getElementById("list");
  for (const entry of entries) {
    const section = element("section");
    section.append(element("h2", entry.version ? `${entry.name} ${entry.version}` : entry.name));
    section.append(element("p", entry.licenses.join(", ")));
    if (entry.url?.startsWith("https://")) {
      const link = element("a", entry.url);
      link.href = entry.url;
      section.append(link);
    }
    const details = element("details");
    details.append(element("summary", "License text"));
    const pre = element("pre");
    details.append(pre);
    details.addEventListener("toggle", async () => {
      if (!details.open || pre.textContent) return;
      const parts = [];
      for (const path of entry.texts) {
        if (!texts.has(path)) texts.set(path, read(path));
        parts.push(await texts.get(path));
      }
      pre.textContent = parts.join("\n\n");
    });
    section.append(details);
    list.append(section);
  }
})();
