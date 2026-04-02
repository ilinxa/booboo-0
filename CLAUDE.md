# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

**booboo** (`com.ilinxa.smartkeyboard`) — an Android accessibility service that adds a floating overlay button system-wide. When tapped, it reads text from the focused input field, sends it to a configurable webhook endpoint, and presents the response in a popup for the user to accept (replace text), copy, or reject.

Personal-use app. No accounts, no analytics, no Play Store.

## Build & Install

```bash
# Build debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Install via ADB (bypasses Android 13+ restricted settings)
adb install app/build/outputs/apk/debug/app-debug.apk
```

JAVA_HOME is set in `gradle.properties` to `C:\Program Files\Eclipse Adoptium\jdk-17.0.17.10-hotspot`. No tests exist.

## Architecture

Single-module app (`app/`), single package (`com.ilinxa.smartkeyboard`), 6 Kotlin files (~675 LOC total).

**Component flow:**

```
SmartAccessibilityService  (core orchestrator, implements OverlayActionListener)
  ├── OverlayManager       (floating button, drag, state: idle/loading/error)
  │   └── ResponsePopup    (accept/copy/reject popup, programmatic UI)
  ├── WebhookClient        (OkHttp POST, implements TextProcessor interface)
  └── PrefsManager         (SharedPreferences wrapper)

MainActivity               (settings UI, independent of the service)
  ├── PrefsManager
  └── WebhookClient        (for "Test Connection" feature)
```

**Key interfaces:**
- `TextProcessor` — `suspend fun processText(text: String): ProcessResult` (sealed: Success/Error). Implemented by WebhookClient, designed to be swappable.
- `OverlayActionListener` — callbacks from overlay to service: `onWebhookButtonTapped()`, `onResponseAccepted(newText)`, `onResponseRejected()`, `onResponseCopied(text)`.
- `ResponsePopup.Callbacks` — `onAccept`, `onReject`, `onCopy`. Implemented inline by OverlayManager.

**Design principles:**
- No singletons — all wiring via constructor-injected callback interfaces
- Overlays use `TYPE_ACCESSIBILITY_OVERLAY` (not `SYSTEM_ALERT_WINDOW`)
- Dual text-reading: `findFocus(FOCUS_INPUT)` primary, event-tracked node fallback
- Coroutines: `Dispatchers.IO` for network, `Main.immediate` for UI callbacks
- `SupervisorJob` scope in service, cancelled in `onDestroy()`

## Key Files

| File | Role |
|------|------|
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/SmartAccessibilityService.kt` | Core service — reads focused text, calls webhook, replaces text via `ACTION_SET_TEXT` |
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/OverlayManager.kt` | Floating button + drag handling + state machine (idle/loading/error) |
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/ResponsePopup.kt` | Popup overlay — built programmatically, not XML |
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/WebhookClient.kt` | HTTP client — JSON body with configurable field names, dot-notation response path parsing |
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/PrefsManager.kt` | SharedPreferences + `WebhookConfig` data class |
| `app/src/main/kotlin/com/ilinxa/smartkeyboard/MainActivity.kt` | Settings screen (single activity, no navigation) |
| `app/src/main/res/xml/accessibility_service_config.xml` | Service capabilities: `canRetrieveWindowContent=true`, listens to VIEW_FOCUSED/TEXT_CHANGED/WINDOW_STATE_CHANGED |
| `docs/IMPLEMENTATION.md` | Full implementation spec (705 lines) |

## Tech Stack

Kotlin 2.0.21, AGP 8.7.3, Gradle 8.11.1, JDK 17. Min SDK 28, Target SDK 35.

**Dependencies:** OkHttp 4.12.0 (not Retrofit — single-endpoint simplicity), Coroutines 1.9.0, Material Components 1.12.0, Lifecycle Runtime KTX 2.10.0. JSON parsing uses Android's built-in `org.json`.

## Conventions

- Dark theme with lime accent (`#AAFF00`). Colors defined in `res/values/colors.xml`.
- All drawables are XML shapes (no PNGs).
- ProGuard rules in `app/proguard-rules.pro` keep OkHttp and Coroutines classes.
- Emulator: use `http://10.0.2.2:<port>` to reach host machine.
