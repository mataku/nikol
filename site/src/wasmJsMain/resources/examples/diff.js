import { ui, register } from "nikol";

const text = `diff --git a/src/greet.go b/src/greet.go
index 3b18e51..a1f2c09 100644
--- a/src/greet.go
+++ b/src/greet.go
@@ -8,5 +8,7 @@ func greet(name string) string {
 \tif name == "" {
-\t\treturn "Hello"
+\t\treturn "こんにちは"
 \t}
+\t// A long line wraps, and its colour reaches the bottom of the row it takes up in the narrow side panel.
 \treturn fmt.Sprintf("Hello, %s", name)
 }
+var admin = "user\u202E // hidden"
`;

register({
  render() {
    return ui.diff("src/greet.go", text);
  },
});
