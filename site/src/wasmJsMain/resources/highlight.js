// Colours the examples' JavaScript as far as a short scanner can: a slash is always read as division or a comment, never as a regular expression, which none of the examples has.
const nikolHighlight = (() => {
  const KEYWORDS = new Set([
    "async", "await", "break", "case", "catch", "class", "const", "continue", "default", "delete", "do", "else", "export",
    "extends", "finally", "for", "from", "function", "if", "import", "in", "instanceof", "let", "new", "of", "return",
    "switch", "this", "throw", "try", "typeof", "var", "void", "while", "yield",
  ]);
  const LITERALS = new Set(["true", "false", "null", "undefined"]);
  // Sticky, so that each step matches where the last one ended without copying the rest of the source.
  const TOKEN = new RegExp([
    /(\/\/[^\n]*|\/\*[\s\S]*?(?:\*\/|$))/.source,
    /("(?:\\.|[^"\\\n])*"?|'(?:\\.|[^'\\\n])*'?)/.source,
    /(`)/.source,
    /(\{)/.source,
    /(\})/.source,
    /(0[xob][\da-f_]+|\d[\d_]*(?:\.\d*)?(?:e[+-]?\d+)?|\.\d+)/.source,
    /([A-Za-z_$][\w$]*)/.source,
    /(\s+|[^\s\w$"'`/{}.]+|[/.])/.source,
  ].join("|"), "iy");
  const KINDS = ["comment", "string", "backtick", "open", "close", "number", "word", "plain"];
  const TEMPLATE_TEXT = /(?:\\[\s\S]|[^`\\$]|\$(?!\{))*/y;
  const CALL = /\s*\(/y;

  const tokens = (source) => {
    const out = [];
    const push = (kind, text) => { if (text) out.push([kind, text]); };
    // One entry per open brace: true for one that opened a template's ${, so that its } goes back into the template.
    const braces = [];
    let at = 0;
    const template = () => {
      TEMPLATE_TEXT.lastIndex = at;
      const end = at + TEMPLATE_TEXT.exec(source)[0].length;
      if (source[end] === "$") {
        push("string", source.slice(at, end));
        push("punctuation", "${");
        braces.push(true);
        at = end + 2;
      } else {
        push("string", source.slice(at, Math.min(end + 1, source.length)));
        at = end + 1;
      }
    };
    while (at < source.length) {
      TOKEN.lastIndex = at;
      const match = TOKEN.exec(source);
      const text = match[0];
      const kind = KINDS[match.findIndex((group, index) => index > 0 && group !== undefined) - 1];
      at += text.length;
      if (kind === "backtick") {
        push("string", text);
        template();
      } else if (kind === "open") {
        braces.push(false);
        push(null, text);
      } else if (kind === "close" && braces.pop()) {
        push("punctuation", text);
        template();
      } else if (kind === "word") {
        CALL.lastIndex = at;
        push(KEYWORDS.has(text) ? "keyword" : LITERALS.has(text) ? "literal" : CALL.test(source) ? "function" : null, text);
      } else {
        push(kind === "comment" || kind === "string" || kind === "number" ? kind : null, text);
      }
    }
    return out;
  };

  // Spans built with textContent, never innerHTML, so that nothing in an example is read as markup.
  const render = (source) => {
    const fragment = document.createDocumentFragment();
    for (const [kind, text] of tokens(source)) {
      if (kind === null) {
        fragment.append(text);
      } else {
        const span = document.createElement("span");
        span.className = `token-${kind}`;
        span.textContent = text;
        fragment.append(span);
      }
    }
    return fragment;
  };

  return { tokens, render };
})();
