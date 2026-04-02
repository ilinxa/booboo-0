# booboo

**AI-powered text assistant overlay for Android.**

booboo adds a floating button to your screen that reads text from any focused input field, sends it to a webhook endpoint you configure, and lets you replace the original text with the response — all without switching apps.

Built for personal use. No accounts, no analytics, no Play Store. Just a clean tool that works.

---

## How It Works

1. **Configure** your webhook endpoint in the settings screen
2. **Enable** the Accessibility Service
3. **Tap** the floating button while typing in any app
4. **Review** the webhook response in a popup overlay
5. **Accept** to replace the text, **Copy** to clipboard, or **Reject** to dismiss

---

## Features

- **System-wide overlay** &mdash; works on top of any app (WhatsApp, Chrome, Notes, etc.)
- **Configurable webhook** &mdash; point it at any HTTP endpoint (n8n, Make, custom API, LLM proxy)
- **Flexible JSON parsing** &mdash; dot-notation path for extracting nested response fields (e.g. `choices.0.message.content`)
- **Custom headers** &mdash; add auth tokens, API keys, or any headers your endpoint needs
- **Draggable button** &mdash; position it anywhere on the right edge; position persists across sessions
- **Tap debounce** &mdash; prevents duplicate requests from rapid taps
- **Minimal permissions** &mdash; only INTERNET and Accessibility Service (no camera, no contacts, no storage)

---

## Screenshots

> *Coming soon*

---

## Tech Stack

| Component | Version |
|---|---|
| Kotlin | 2.0.21 |
| Android Gradle Plugin | 8.7.3 |
| Gradle | 8.11.1 |
| OkHttp | 4.12.0 |
| Kotlin Coroutines | 1.9.0 |
| Material Components | 1.12.0 |
| Lifecycle Runtime KTX | 2.10.0 |
| Min SDK | 28 (Android 9.0) |
| Target SDK | 35 (Android 15) |

---

## Architecture

```
com.ilinxa.smartkeyboard/
├── PrefsManager.kt              SharedPreferences + WebhookConfig data class
├── WebhookClient.kt             TextProcessor interface + OkHttp implementation
├── ResponsePopup.kt             Popup overlay UI (Accept / Copy / Reject)
├── OverlayManager.kt            Floating button + drag + state machine
├── SmartAccessibilityService.kt Core service, bridges accessibility with overlay
└── MainActivity.kt              Settings UI
```

**Key design decisions:**
- **Callback interfaces** for all component communication — no singletons, no static references
- **`TextProcessor` interface** makes the webhook client swappable
- **`TYPE_ACCESSIBILITY_OVERLAY`** for overlays — no `SYSTEM_ALERT_WINDOW` permission needed at runtime
- **Dual text-reading strategy** — `findFocus()` primary, event-tracked node fallback
- **Coroutines on `Dispatchers.IO`** for network calls, `Main.immediate` for UI callbacks

---

## Build

**Prerequisites:**
- Android SDK with build-tools for API 35
- JDK 17+

**Build the debug APK:**

```bash
./gradlew assembleDebug
```

**Output:** `app/build/outputs/apk/debug/app-debug.apk`

---

## Install

**Via ADB (recommended):**

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

> ADB installation bypasses Android 13+ restricted settings — no extra steps needed.

**Via file manager (sideload):**

Transfer the APK to your device and open it. On Android 13+, you'll need to allow restricted settings after the first attempt to enable the Accessibility Service:

1. Try to enable the service (it gets blocked — this is expected)
2. Go to **Settings > Apps > booboo > three-dot menu > Allow restricted settings**
3. Authenticate with PIN/fingerprint
4. Return to Accessibility Settings and enable

**Samsung One UI 6+ users:** Disable Auto Blocker first: **Settings > Security > Auto Blocker > Off**

---

## Configuration

| Field | Description | Default |
|---|---|---|
| **Endpoint URL** | Your webhook URL (`http://` or `https://`) | — |
| **Request Field Name** | JSON key for the input text in the POST body | `text` |
| **Response Field Path** | Dot-notation path to extract from JSON response | `result` |
| **Custom Headers** | One per line, `Key: Value` format | `Content-Type: application/json` |
| **Timeout** | Request timeout in seconds | `30` |

**Example: OpenAI-compatible endpoint**

```
Endpoint URL:       https://api.example.com/v1/chat/completions
Request Field Name: prompt
Response Field Path: choices.0.message.content
Custom Headers:     Content-Type: application/json
                    Authorization: Bearer sk-your-key-here
Timeout:            60
```

**Emulator note:** Use `http://10.0.2.2:<port>` to reach your host machine from the Android emulator.

---

## Project Structure

```
smart-keyboard/
├── app/
│   ├── build.gradle.kts              App module build config
│   ├── proguard-rules.pro            OkHttp + Coroutines keep rules
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/com/ilinxa/smartkeyboard/
│       │   ├── PrefsManager.kt
│       │   ├── WebhookClient.kt
│       │   ├── ResponsePopup.kt
│       │   ├── OverlayManager.kt
│       │   ├── SmartAccessibilityService.kt
│       │   └── MainActivity.kt
│       └── res/
│           ├── drawable/             11 XML drawables (buttons, cards, inputs, icons)
│           ├── layout/               activity_main.xml
│           ├── values/               colors.xml, strings.xml, themes.xml
│           └── xml/                  accessibility_service_config.xml
├── build.gradle.kts                  Root build file (AGP 8.7.3 + Kotlin 2.0.21)
├── settings.gradle.kts
├── gradle.properties
├── docs/
│   └── IMPLEMENTATION.md             Full implementation document
└── plan/
    └── README.txt                    Original project plan
```

---

## Permissions

| Permission | Reason |
|---|---|
| `INTERNET` | Send text to webhook endpoint |
| `SYSTEM_ALERT_WINDOW` | Declared as fallback; not required at runtime — overlays use `TYPE_ACCESSIBILITY_OVERLAY` |
| **Accessibility Service** | Read focused text fields, replace text via `ACTION_SET_TEXT`, display overlay |

The Accessibility Service only tracks `TYPE_VIEW_FOCUSED` events to identify editable text fields. It does not log keystrokes, read notifications, or access any data beyond the currently focused input.

---

## Edge Cases

| Scenario | Handling |
|---|---|
| No text field focused | Toast: "Tap a text field first" |
| Empty text field | Toast: "Type something first" |
| Webhook timeout | Error toast with timeout duration |
| Network unreachable | Error toast: "Network error" |
| Response field path not found | Falls back to raw response body |
| Target app blocks text replacement | Toast: "Couldn't replace text — use Copy instead" |
| Rapid button taps | Debounced — ignored while processing |
| Service killed by OS | Overlay removed; user re-enables from settings |

---

## Design

Dark gray base with lime accent.

| Token | Hex | Role |
|---|---|---|
| `bg_primary` | `#121212` | App background |
| `bg_card` | `#1E1E1E` | Card surfaces |
| `accent_primary` | `#AAFF00` | Lime — buttons, floating button, labels |
| `accent_error` | `#FF5252` | Error states |
| `accent_warning` | `#FFD740` | Samsung warning card |
| `text_primary` | `#F0F0F0` | Primary text |
| `text_secondary` | `#9E9E9E` | Labels, secondary content |

---

## License

Personal use. Not published to any app store.

---

## Acknowledgments

Built with [OkHttp](https://square.github.io/okhttp/), [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines), and [Material Components for Android](https://github.com/material-components/material-components-android).
