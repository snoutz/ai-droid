# ai-droid

On-device LLM chat app for Android — runs a ≤5 GB GGUF model locally, exposes an **OpenAI-compatible API** on `localhost:2345`, and renders **Markdown + LaTeX formulas** like ChatGPT/Gemini.

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="ai-droid icon"/>
</p>

---

## ✨ Features

- **100% on-device inference** — no network calls for generation
- **OpenAI-compatible REST API** — `/v1/chat/completions` (streaming + non-streaming), `/v1/models`, `/health`
- **Foreground service + `BOOT_COMPLETED` receiver** — keeps model loaded, auto-starts on boot
- **ChatGPT-style dark UI** — dark-only Material3 theme, user/assistant bubbles, copy-to-clipboard
- **Markwon rendering** — syntax-highlighted code blocks, GitHub-flavored tables, **LaTeX math via JLatexMath**
- **Session persistence** — chats survive restarts, auto-restore on model load
- **Model switcher** — pick any `.gguf` from device storage
- **Settings** — port, temperature, max tokens, context size, system prompt, auto-start toggle
- **Custom app icon** — blue rounded-square robot logo

---

## 📸 Screenshots

| Chat (LaTeX rendered) | Settings | Model picker |
|---|---|---|
| *LaTeX formulas render as √ with overbar, superscripts, proper spacing* | *Port, temp, context, system prompt* | *GGUF file selector* |

---

## 🏗️ Requirements

| Tool | Version |
|------|---------|
| JDK | 17 |
| Android SDK | API 34 (compile), minSdk 24 |
| NDK | 27.1 (r27) |
| Gradle | 8.14+ (wrapper included) |
| Device/emulator | 8 GB+ RAM recommended (for ≤5 GB models) |

---

## 🚀 Quick Start

### 1. Clone & build

```bash
git clone https://github.com/YOUR_USERNAME/ai-droid.git
cd ai-droid
./gradlew :app:assembleDebug   # ~1–5 min, produces app-debug.apk (~127 MB)
```

### 2. Install on device/emulator

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 3. Add a model

- Download a GGUF (e.g. **Qwen2-0.5B-Instruct-Q4_K_M** ~333 MB, or any ≤5 GB model)
- Place it on device storage (Downloads, or any folder)
- Open app → tap **folder icon** → select the `.gguf` file
- Wait for "Loaded model: … (Ready for chat and API clients)"

### 4. Chat locally

- Type a message → model replies streamed token-by-token
- Formulas like `[ d = \sqrt{p^2 + l^2} ]` render as **$d = \sqrt{p^2 + l^2}$**

### 5. Use the local OpenAI-compatible API

```bash
# From same device (termux, adb shell, or another app on localhost)
curl -X POST http://localhost:2345/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"model":"qwen2-0.5b","messages":[{"role":"user","content":"Hi!"}],"stream":true}'
```

- Default port: **2345** (changeable in Settings)
- Endpoints:
  - `POST /v1/chat/completions` — streaming & non-streaming
  - `GET  /v1/models` — lists loaded model
  - `GET  /health` — `{ "status": "ok" }`

---

## 🔧 Configuration

All settings persisted via **DataStore** (survive reinstalls):

| Setting | Default | Description |
|---------|---------|-------------|
| API Port | `2345` | Local server port |
| Auto-start | `on` | Start foreground service on boot |
| Temperature | `0.7` | Sampling temperature |
| Max tokens | `512` | Max new tokens per response |
| Context size | `2048` | Context window (model-dependent) |
| System prompt | *(empty)* | Prepended to every conversation |

---

## 📂 Project Structure

```
llama.android/
├── app/                          # Android app module
│   ├── src/main/
│   │   ├── java/com/example/llama/
│   │   │   ├── MainActivity.kt       # UI, chat, model loading, API server lifecycle
│   │   │   ├── MessageAdapter.kt     # RecyclerView + Markwon (LaTeX fix: [...] → $$...$$)
│   │   │   ├── OpenAiServer.kt       # NanoHTTPD OpenAI-compatible endpoints
│   │   │   ├── LlmForegroundService.kt # Keeps model alive, shows persistent notification
│   │   │   ├── BootReceiver.kt       # BOOT_COMPLETED → starts service
│   │   │   ├── Prefs.kt              # DataStore preferences
│   │   │   ├── SessionStore.kt       # JSON session save/load
│   │   │   └── BootReceiver.kt
│   │   ├── res/                      # Layouts, drawables, themes, icons
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── lib/                            # JNI bridge (arm64-v8a, x86_64)
│   └── src/main/cpp/ai_chat.cpp    # llama.cpp bindings: load, generate, set_temp, set_ctx
├── gradle/libs.versions.toml       # Dependency versions (Markwon 4.6.2, etc.)
└── settings.gradle.kts
```

---

## 🧠 LaTeX Rendering Details

The model (Qwen, Llama, etc.) outputs formulas inside **square brackets**:

```
[ d = \sqrt{p^2 + l^2} ]
```

`JLatexMathPlugin` (v4.6.2) only recognises **`$$...$$`** (double-dollar) per its inline regex `(\${2})([\s\S]+?)\1`.

**Fix in `MessageAdapter.kt`:**  
`toRenderableMarkdown()` converts every `[...]` containing LaTeX metacharacters (`\`, `=`, `^`, `_`) → `$$...$$` before handing to Markwon. Single `$...$` with backslashes are also upgraded.

Result: formulas render with **real √ radical, superscripts, proper spacing** — identical to ChatGPT/Gemini.

---

## 🛠️ Building from Source (Advanced)

```bash
# 1. Install JDK 17, Android SDK (cmdline-tools), NDK 27
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH

# 2. Accept licenses
yes | sdkmanager --licenses

# 3. Install platforms
sdkmanager "platforms;android-34" "build-tools;34.0.0" "platform-tools" "ndk;27.1.12297939"

# 4. Clone llama.cpp with android submodule
git clone --recurse-submodules https://github.com/ggml-org/llama.cpp
cd llama.cpp/examples/llama.android

# 5. Copy this project's modifications over, or just build this repo directly
./gradlew :app:assembleDebug
```

---

## 📦 APK

Pre-built debug APK (if you don't want to compile):

- **`app/build/outputs/apk/debug/app-debug.apk`** (~127 MB)

Install with `adb install -r app-debug.apk`.

---

## 🔒 Permissions

| Permission | Reason |
|------------|--------|
| `FOREGROUND_SERVICE` | Keep model loaded in background |
| `FOREGROUND_SERVICE_DATA_SYNC` | API server traffic |
| `RECEIVE_BOOT_COMPLETED` | Auto-start on boot |
| `INTERNET` | Localhost API (no external network) |
| `READ_EXTERNAL_STORAGE` / `READ_MEDIA_FILES` | Pick GGUF files |

**No external network access** — all inference is on-device.

---

## 🐛 Known Issues / Limitations

- **Model size ≤ ~5 GB** (8 GB RAM device) — larger models may OOM
- **First load takes ~10–30 s** (model mmap + vocab)
- **Only arm64-v8a / x86_64** — no 32-bit ARM builds
- **LaTeX scale fixed at 0.9×** — adjust in `MessageAdapter.kt` if needed
- **No conversation export** — sessions stored locally as JSON

---

## 📄 License

This project builds on:

- **llama.cpp** — MIT License (GGML org)
- **Markwon** — Apache-2.0 (Noties)
- **JLatexMath (Android port)** — GPL-2.0+ (RuNoties)
- **NanoHTTPD** — BSD-3-Clause

The app code in this repo is released under **MIT License** — see `LICENSE`.

---

## 🙏 Credits

- [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp) — core inference engine
- [Noties/Markwon](https://github.com/noties/Markwon) — Markdown rendering
- [RuNoties/JLatexMath-Android](https://github.com/ruslansoft/JLatexMath-Android) — LaTeX math rendering
- [NanoHttpd/NanoHttpd](https://github.com/NanoHttpd/nanohttpd) — lightweight HTTP server

---

## 💬 Support

Open an issue on GitHub for bugs, feature requests, or questions.

**Happy on-device chatting!** 🤖📱