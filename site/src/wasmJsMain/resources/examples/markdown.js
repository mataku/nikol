import { ui, register } from "nikol";

const text = `# Release notes

Some **bold**, some *emphasis* and some \`code\`.

- [x] Draw lenses in the browser
- [ ] Publish the catalog

> Text from a file is drawn, never run.

| Part | Where |
|---|---|
| \`ui.switch\` | Inputs |
| \`ui.badge\` | Text |

---

\`\`\`js
ui.switch("wifi", on)
\`\`\`
`;

register({
  render() {
    return ui.markdown("notes", text);
  },
});
