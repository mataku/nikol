# Third-party licenses

The About window (the app menu's About Nikol) lists every library in the app with its license text, as their licenses require. Read this before adding or upgrading a dependency, a native library, a font or a theme.

- Jars come from cashapp/licensee: `licenseeJvm` writes `app/build/reports/licensee/jvm/artifacts.json`, which the build copies into the app. The `licensee` block in `app/build.gradle.kts` allows only the licenses whose text is in `app/src/jvmMain/resources/acknowledgements/texts/`, named by SPDX id. A dependency under another license fails the build; read its terms, then add the text there and the id to `allow`.
- Native code is listed by hand in `app/src/jvmMain/resources/acknowledgements/native.json`, with each project's own license file under `native/`, since MIT and BSD need its copyright line: libghostty-vt and what it links in (Ghostty lists it in `deps/libghostty-vt-third-party.json`), and Skia with the libraries Skiko's dylib links in (see "What Skiko carries" below). The jar of quickjs-kt carries its own native library, QuickJS and c-vector (header only), which licensee cannot see, so they are listed there too, with the QuickJS version from `quickjs/native/quickjs/VERSION` in quickjs-kt's repository. As of quickjs-kt 1.1.4, QuickJS is 2026-06-04. Update it when `scripts/build-native.sh` pins another libghostty-vt, quickjs-kt is upgraded, or a native library is added.
- The built-in Light and Dark themes' colors are listed in `native.json` too, with their MIT licenses: Primer Primitives for the interface colors (taken through kDiffViewer), and the GitHub VS Code Theme as converted by iTerm2-Color-Schemes for the terminal colors.
- The JetBrains Runtime that the app bundles in `Contents/runtime/` is listed in `native.json` too, under GPLv2 with the Classpath Exception, with the OpenJDK `LICENSE` file (the same in every OpenJDK and JBR release, so it has no version to keep up to date). jlink also keeps the runtime's own `legal/` folder, which holds the notices of the libraries inside the JDK; the entry's link to JBR's repository is where its source for each release can be found.
- The Figtree font that the interface uses by default (`ui-core/src/jvmMain/resources/fonts/`) is listed in `native.json` too, with its SIL Open Font License, which asks for the copyright line and license text to travel with the font.
- `InstructionsTest` (`lint/architecture`) fails when the version of quickjs-kt, Compose Multiplatform or libghostty-vt that Nikol is built with is not the one named on this page or in `native.json`, so that an upgrade does not leave the list behind.
- `AcknowledgementResourcesTest` fails when an entry points at a text that is missing.

## What Skiko carries

Skiko's artifacts ship no notices of their own, and licensee sees Skiko as one Apache-2.0 jar, yet its binaries link in Skia's third-party libraries, whose licenses ask for their notices to travel with the binary. Nikol lists them itself. As of Skiko 0.156.1 (what Compose Multiplatform 1.13.0 brings; Skia `m156-6416302ae5`, emsdk 4.0.7), taken from `coreDependencies` in Skiko's `skiko/build.gradle.kts` and each library's commit in Skia's `DEPS`:

- In both the macOS dylib and the browser's wasm: ICU, HarfBuzz, libjpeg-turbo, libpng, Expat, zlib (with Chromium's additions), libwebp and Wuffs 0.3, listed as "Wuffs (Skia)" apart from libghostty-vt's Wuffs 0.4.
- In the dylib only: Piex, the DNG SDK and the Vulkan Memory Allocator. The dylib uses the system's libc++.
- In the wasm only: FreeType, Brotli, and Emscripten's runtime with musl, libc++, libc++abi and compiler-rt.

Each text is the library's own license file at that commit, unchanged; where the license file has no copyright line, the lines from a source file's header come first, as for Wuffs, Piex and the DNG SDK. Two licenses ask for a sentence of their own, which Nikol writes in a separate file before the license: `dng_sdk-credit.txt` for the DNG SDK's patent license, and `freetype-credit.txt` for the FreeType Project License.

When Skiko is upgraded, read its `dependencies.skia` and `skiko.emsdk.version` in `skiko/gradle.properties` and its `coreDependencies`, then each library's commit in Skia's `DEPS` at that tag, and update the versions and texts that changed, add what is new and remove what is gone.

## The catalog page

The lens component catalog that `site` publishes ships too, so its `licenses.html` lists what it carries. licensee runs on the page's `wasmJs` target with the same `allow` list, and `catalogAcknowledgements` (`site/build.gradle.kts`) copies its report next to two lists: the entries of the app's `native.json` that the page carries too, taken by name (Skia and the libraries both Skiko builds link in, Figtree and the sources of the theme colors), and the page's own `site/acknowledgements/native.json`, which holds what only the wasm build carries. Taking the shared ones from the app's list keeps one place to update a version; the task fails when a named entry is missing from it.

## The nikol command's archive

The `nikol` command released on its own (`tooling.md`, "Releasing the nikol command") has no About window, so `scripts/package-cli.sh` writes `THIRD-PARTY-NOTICES.txt` into its archive: the libraries the command links, listed by hand in the script, with the texts from `acknowledgements/` that the app shows. Update the list when a dependency of `cli/`, or of a module it depends on, is added or removed.
