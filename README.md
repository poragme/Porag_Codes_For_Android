# Porag Codes

A free Android code editor by **Porag Apps**.

Write and run code on your phone in 25+ languages with syntax highlighting, auto-suggestions and a modern dark UI.

## Features

- **28 languages with syntax highlighting:** Python, HTML, HTML5, CSS, JavaScript, TypeScript, Java, Kotlin, C, C++, C#, Go, Rust, Bash, Shell, PHP, Ruby, Swift, Dart, SQL, XML, JSON, YAML, Lua, Perl, R, Scala, Markdown
- **Run code:**
  - Python runs **fully offline** on the device (Skulpt engine), including working `input()` via an on-screen dialog
  - JavaScript runs offline too, with `console.log` captured
  - HTML gets a live preview
  - Other languages (C, C++, Go, Rust, Java, Kotlin, C#, PHP, Ruby, Bash, Lua, Perl, R, Scala, SQL, TypeScript) run through the free Judge0 CE online compiler (needs internet)
- **Auto-suggestions** while you type — keywords, builtins, methods and snippets (including Python `import` snippets, offered in the right context)
- Line numbers, symbol bar for fast phone coding, find, undo/redo, font-size control
- Open/save real files via the Android Storage Access Framework (no storage permission needed)
- Only permission: INTERNET (used solely by the online Run feature)

## Download

Get the latest APK from the [Releases](../../releases) page, or from the project files shared by Porag Apps.

## Building

The app is plain Java + Android SDK with no Gradle/AndroidX. It is built manually:

```
aapt2 compile/link → javac → d8 → zipalign → apksigner
```

See `BUILD_NOTES.md` in the release files for the exact pipeline used for the shipped APKs (Android SDK platform 34, build-tools 34.0.0, JDK 17).

## Credits

- Developed by **Porag Apps**
- Python execution powered by [Skulpt](https://skulpt.org/) (bundled in `assets/`)
- Online execution for other languages by [Judge0 CE](https://ce.judge0.com/)

## License

MIT — see [LICENSE](LICENSE).
