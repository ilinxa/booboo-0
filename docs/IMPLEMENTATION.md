# booboo - Comprehensive Implementation Document

**Project:** ilinxa_text_editor  
**Application Name:** booboo  
**Package:** com.ilinxa.smartkeyboard  
**Version:** 1.0  
**Last Updated:** April 2026

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [What Is booboo?](#2-what-is-booboo)
3. [Why Was It Built?](#3-why-was-it-built)
4. [How Does It Work?](#4-how-does-it-work)
5. [Architecture](#5-architecture)
6. [Tech Stack](#6-tech-stack)
7. [Features](#7-features)
8. [Project Structure](#8-project-structure)
9. [Source Code — File-by-File Breakdown](#9-source-code--file-by-file-breakdown)
10. [UI & Design System](#10-ui--design-system)
11. [Data Flow & State Machine](#11-data-flow--state-machine)
12. [Android Resource Files](#12-android-resource-files)
13. [Build System](#13-build-system)
14. [Installation & Setup](#14-installation--setup)
15. [Configuration Guide](#15-configuration-guide)
16. [Edge Cases & Error Handling](#16-edge-cases--error-handling)
17. [Security & Privacy](#17-security--privacy)
18. [Developer Guide](#18-developer-guide)
19. [Permissions Deep Dive](#19-permissions-deep-dive)
20. [Design Decisions — Why We Did It This Way](#20-design-decisions--why-we-did-it-this-way)

---

## 1. Project Overview

**booboo** is a personal-use Android application that adds a floating overlay button on screen. When tapped, it reads the currently focused text input field via Android's Accessibility Service, sends the text to a user-configured webhook endpoint (HTTP POST), and presents a popup with the response. The user can then accept (replace the original text), copy the response to clipboard, or dismiss.

| Attribute | Value |
|---|---|
| Project Name (Gradle) | `ilinxa_text_editor` |
| Application Name | `booboo` |
| Package Name | `com.ilinxa.smartkeyboard` |
| Min SDK | 28 (Android 9.0 Pie) |
| Target SDK | 35 (Android 15) |
| Compile SDK | 35 |
| Language | Kotlin 2.0.21 |
| Build System | Gradle 8.11.1 + AGP 8.7.3 |

---

## 2. What Is booboo?

booboo is a **system-wide text assistant overlay** for Android. It sits on top of any app — WhatsApp, Chrome, Notes, any text editor — and provides AI-powered (or webhook-powered) text processing without the user ever leaving the current app.

**In plain terms:** You type something in any app. You tap the floating booboo button. It reads your text, sends it to your configured endpoint (an LLM API, an n8n workflow, a custom server), and shows you the response. You tap Accept to replace your text, Copy to grab it, or Reject to dismiss.

**What it is NOT:**
- Not a custom keyboard (it works alongside any keyboard)
- Not a clipboard manager
- Not an app that requires user accounts or collects data
- Not published to any app store

---

## 3. Why Was It Built?

**Problem:** Using AI text assistants requires switching apps. You copy text, open ChatGPT/Claude, paste, wait, copy the response, switch back, paste again. This breaks flow, especially on mobile.

**Solution:** booboo eliminates the app-switching loop. It reads text directly from any focused input field using the Accessibility Service, processes it through any HTTP endpoint, and replaces the text in-place. The entire interaction happens in an overlay — the user never leaves the app they're working in.

**Why a webhook and not a built-in AI?**
- Maximum flexibility — point it at OpenAI, Claude, a local LLM, an n8n workflow, a custom API, anything
- No API keys hardcoded into the app
- The user controls what happens with their text
- Works offline if the endpoint is local

**Why an Accessibility Service and not a custom keyboard?**
- A custom keyboard would replace the user's preferred keyboard
- The Accessibility Service can read AND write to any text field in any app
- `TYPE_ACCESSIBILITY_OVERLAY` windows don't require the `SYSTEM_ALERT_WINDOW` permission at runtime
- Works across all apps without per-app integration

---

## 4. How Does It Work?

### User Flow (Step by Step)

```
1. User opens booboo app → configures webhook endpoint + settings
2. User enables the Accessibility Service in Android Settings
3. A floating button (booboo mascot icon) appears on the right edge of the screen
4. User opens any app (WhatsApp, Chrome, Notes, etc.) and types in a text field
5. User taps the floating button
6. booboo reads the text from the currently focused input field
7. Button shows a loading spinner
8. Text is sent as HTTP POST to the configured webhook endpoint
9. Response is received and parsed using the configured JSON field path
10. A popup overlay appears showing the original text and the suggestion
11. User chooses:
    - Accept → text in the field is replaced with the response
    - Copy → response is copied to clipboard
    - Reject → popup is dismissed, original text untouched
12. Floating button returns to idle state
```

### Technical Flow

```
[User Tap]
    ↓
[OverlayManager.onTouchListener → tap detected]
    ↓
[OverlayActionListener.onWebhookButtonTapped()]
    ↓
[SmartAccessibilityService.onWebhookButtonTapped()]
    ↓
[getCurrentText() → findFocus(FOCUS_INPUT) → node.text]
    ↓
[Validation: null check, blank check]
    ↓
[overlayManager.setLoadingState()]
    ↓
[serviceScope.launch { textProcessor.processText(text) }]
    ↓
[WebhookClient: build JSON → OkHttp POST → parse response]
    ↓
[ProcessResult.Success or ProcessResult.Error]
    ↓
[Success → overlayManager.showResponse(original, response)]
[Error → showToast(message) + overlayManager.setErrorState()]
    ↓
[ResponsePopup: user sees Original + Suggestion]
    ↓
[Accept → replaceText(newText) via ACTION_SET_TEXT]
[Copy → ClipboardManager.setPrimaryClip()]
[Reject → dismiss popup]
    ↓
[onPopupDismissed() → button returns to idle]
```

---

## 5. Architecture

### Component Diagram

```
┌─────────────────────────────────────────────────────────────────┐
│                        Android System                           │
│                                                                 │
│  ┌────────────────────┐     ┌────────────────────────────────┐  │
│  │   MainActivity     │     │   SmartAccessibilityService    │  │
│  │   (Settings UI)    │     │   (Core Service)               │  │
│  │                    │     │                                │  │
│  │  - Configure       │     │  - Listens to focus events     │  │
│  │    webhook         │     │  - Reads focused text fields   │  │
│  │  - Test connection │     │  - Replaces text               │  │
│  │  - Enable service  │     │  - Orchestrates all components │  │
│  └────────┬───────────┘     └──────┬────────────┬────────────┘  │
│           │                        │            │               │
│           │ reads/writes           │ owns       │ owns          │
│           ▼                        ▼            ▼               │
│  ┌────────────────────┐  ┌──────────────┐ ┌──────────────────┐  │
│  │   PrefsManager     │  │ OverlayManager│ │  WebhookClient  │  │
│  │                    │  │              │ │  (TextProcessor) │  │
│  │  - SharedPrefs     │  │ - Float btn  │ │                  │  │
│  │  - WebhookConfig   │  │ - Drag logic │ │  - OkHttp        │  │
│  │  - Button position │  │ - State mgmt │ │  - JSON parsing  │  │
│  └────────────────────┘  │ - Shows popup│ │  - Error handling│  │
│                          └──────┬───────┘ └──────────────────┘  │
│                                 │ creates                       │
│                                 ▼                               │
│                          ┌──────────────┐                       │
│                          │ ResponsePopup│                       │
│                          │              │                       │
│                          │ - Dim layer  │                       │
│                          │ - Card UI    │                       │
│                          │ - 3 buttons  │                       │
│                          └──────────────┘                       │
└─────────────────────────────────────────────────────────────────┘
```

### Component Roles

| Component | Role | Communication |
|---|---|---|
| `SmartAccessibilityService` | Core orchestrator. Bridges Android accessibility APIs with overlay and webhook. | Implements `OverlayActionListener`. Owns OverlayManager and WebhookClient. |
| `OverlayManager` | Manages the floating button and response popup lifecycle. Handles drag, tap detection, loading/error/idle states. | Calls `OverlayActionListener` methods on the service. Creates ResponsePopup instances. |
| `ResponsePopup` | Programmatic overlay UI. Shows original text, suggestion, and three action buttons. | Calls `ResponsePopup.Callbacks` on OverlayManager. |
| `WebhookClient` | HTTP layer. Implements `TextProcessor`. Sends text to endpoint, parses JSON response. | Returns `ProcessResult` (sealed class: Success or Error). |
| `PrefsManager` | Persistence layer. Wraps SharedPreferences. Provides `WebhookConfig` data class. | Read by WebhookClient, OverlayManager, and MainActivity. Written by MainActivity. |
| `MainActivity` | Settings screen. Configures webhook, tests connection, navigates to Accessibility Settings. | Reads/writes PrefsManager. Creates temporary WebhookClient for testing. |

### Key Design Patterns

| Pattern | Where | Why |
|---|---|---|
| **Callback Interface** | `OverlayActionListener`, `ResponsePopup.Callbacks` | Decouples components. No singletons, no static references, no event bus. Each component communicates through typed interfaces. |
| **Strategy Pattern** | `TextProcessor` interface + `WebhookClient` implementation | Makes the text processing backend swappable. Could be replaced with a local LLM, a mock for testing, etc. |
| **Sealed Class** | `ProcessResult` (Success / Error) | Type-safe result handling. Compiler ensures all cases are handled in `when` expressions. |
| **Data Class** | `WebhookConfig` | Immutable configuration snapshot. Clean separation between storage (PrefsManager) and usage (WebhookClient). |
| **State Machine** | OverlayManager button states (idle → loading → response/error → idle) | Prevents invalid state transitions. Debounces taps during processing. |

---

## 6. Tech Stack

| Component | Technology | Version | Why This Choice |
|---|---|---|---|
| Language | Kotlin | 2.0.21 | Modern, null-safe, coroutine-native. Industry standard for Android. |
| Android Gradle Plugin | AGP | 8.7.3 | Stable release. Deliberately avoided 9.x which introduces breaking changes. |
| Gradle | Gradle | 8.11.1 | Compatible with AGP 8.7.3. |
| HTTP Client | OkHttp | 4.12.0 | The gold standard for Android HTTP. Efficient, well-tested, supports timeouts and custom headers natively. |
| Async | Kotlin Coroutines | 1.9.0 | Structured concurrency. `Dispatchers.IO` for network, `Main.immediate` for UI callbacks. No callback hell. |
| UI Framework | Material Components | 1.12.0 | Snackbar. Used standard `Button` + custom XML drawables for the rest. |
| Lifecycle | Lifecycle Runtime KTX | 2.10.0 | `lifecycleScope` for safe coroutine launching in MainActivity. |
| JDK | Eclipse Adoptium | 17 | Required by AGP 8.x. |
| JSON | `org.json` (Android built-in) | — | No extra dependency needed. Sufficient for our JSON parsing needs. |

**What we deliberately did NOT use:**
- No Jetpack Compose (overkill for one settings screen)
- No Room/SQLite (SharedPreferences is sufficient for 6 key-value pairs)
- No Retrofit (OkHttp directly is simpler for a single POST endpoint)
- No Hilt/Dagger (no dependency graph complex enough to justify it)
- No version catalog (direct dependency declarations in `build.gradle.kts` — simpler for a single-module project)

---

## 7. Features

### Core Features

| Feature | How It Works |
|---|---|
| **System-wide overlay** | Uses `TYPE_ACCESSIBILITY_OVERLAY` to display on top of any app. No `SYSTEM_ALERT_WINDOW` permission needed at runtime. |
| **Text reading** | Dual strategy: `findFocus(FOCUS_INPUT)` as primary (real-time), event-tracked `AccessibilityNodeInfo` as fallback. |
| **Text replacement** | `AccessibilityNodeInfo.ACTION_SET_TEXT` replaces text in the focused field without clipboard. |
| **Configurable webhook** | Any HTTP POST endpoint. Custom JSON field names, response path, headers, timeout. |
| **JSON path navigation** | Dot-notation path traversal (`choices.0.message.content`) for extracting nested response fields. Supports JSONObject and JSONArray indexing. |
| **Custom headers** | Multi-line input, `Key: Value` format. Add auth tokens, API keys, content types. |
| **Draggable button** | Vertical drag on the right edge. Position persisted to SharedPreferences across sessions. |
| **Tap vs. drag detection** | 10dp movement threshold. Below = tap (trigger webhook). Above = drag (reposition). |
| **Loading state** | Button icon swaps to ProgressBar spinner during processing. |
| **Error state** | Button flashes red (#FF5252) for 1 second on error. Toast shows the error message. |
| **Response popup** | Full-screen dim overlay + centered card. Shows original text and suggestion in scrollable areas (max 150dp height). Three action buttons: Reject, Copy, Accept. |
| **Clipboard copy** | Uses `ClipboardManager.setPrimaryClip()` with label "booboo". |
| **Connection test** | Sends `"test"` as the input text to the configured endpoint from the settings screen. |
| **Service status indicator** | Real-time check via `AccessibilityManager.getEnabledAccessibilityServiceList()`. Green badge when enabled, red when disabled. |

### Non-Features (by design)

- No user accounts or authentication
- No analytics or telemetry
- No data collection beyond the configured webhook URL
- No notification access
- No keystroke logging
- No camera, contacts, or storage permissions
- No Play Store distribution

---

## 8. Project Structure

```
D:\AndroidStudioProjects\MyApplication3\
├── app/
│   ├── build.gradle.kts              App-level build config
│   ├── proguard-rules.pro            OkHttp + Coroutines keep rules
│   └── src/main/
│       ├── AndroidManifest.xml       Permissions, Activity, Service
│       ├── kotlin/com/ilinxa/smartkeyboard/
│       │   ├── PrefsManager.kt       SharedPreferences + WebhookConfig
│       │   ├── WebhookClient.kt      TextProcessor interface + OkHttp
│       │   ├── ResponsePopup.kt      Popup overlay UI (programmatic)
│       │   ├── OverlayManager.kt     Floating button + drag + states
│       │   ├── SmartAccessibilityService.kt  Core service
│       │   └── MainActivity.kt       Settings UI
│       └── res/
│           ├── drawable/             13 XML drawables
│           │   ├── ic_launcher_foreground.xml  App icon (booboo mascot)
│           │   ├── ic_launcher_background.xml  Solid orange background
│           │   ├── ic_magic.xml               Sparkle icon (header)
│           │   ├── bg_floating_button.xml     56dp dark oval
│           │   ├── bg_popup.xml               Popup card background
│           │   ├── bg_card.xml                Settings card background
│           │   ├── bg_input.xml               Text input background
│           │   ├── bg_btn_primary.xml         Lime button (Save, Enable)
│           │   ├── bg_btn_secondary.xml       Outlined button (Test)
│           │   ├── bg_header_icon.xml         Icon badge in header
│           │   ├── bg_status_enabled.xml      Green status badge
│           │   ├── bg_status_disabled.xml     Red status badge
│           │   └── bg_warning_card.xml        Samsung warning card
│           ├── layout/
│           │   └── activity_main.xml          Settings screen layout
│           ├── mipmap-anydpi-v26/
│           │   ├── ic_launcher.xml            Adaptive icon
│           │   └── ic_launcher_round.xml      Round adaptive icon
│           ├── mipmap-{mdpi..xxxhdpi}/        Legacy webp icons
│           ├── values/
│           │   ├── colors.xml                 Full color palette
│           │   ├── strings.xml                All user-facing strings
│           │   └── themes.xml                 AppTheme definition
│           └── xml/
│               └── accessibility_service_config.xml
├── build.gradle.kts                  Root build (AGP 8.7.3 + Kotlin 2.0.21)
├── settings.gradle.kts               Project name: ilinxa_text_editor
├── gradle.properties                 JDK path, AndroidX, memory
├── gradle/wrapper/
│   └── gradle-wrapper.properties     Gradle 8.11.1
├── docs/
│   ├── IMPLEMENTATION.md             This document
│   └── masked-svgrepo-com.svg        Source SVG for app icon
├── plan/
│   └── README.txt                    Original project plan
└── README.md                         GitHub README
```

---

## 9. Source Code — File-by-File Breakdown

### 9.1 PrefsManager.kt

**What:** Persistence layer wrapping Android SharedPreferences.

**Why:** A single source of truth for all user settings. Clean property-based access instead of scattered `getSharedPreferences()` calls.

**How:**

```kotlin
data class WebhookConfig(
    val url: String,
    val inputFieldName: String,
    val outputFieldPath: String,
    val headers: Map<String, String>,
    val timeoutSeconds: Int
)

class PrefsManager(context: Context) {
    private val prefs = context.getSharedPreferences("smart_keyboard_prefs", Context.MODE_PRIVATE)
    // 6 properties with getters/setters
    // getWebhookConfig() assembles the data class from individual properties
}
```

**Key details:**
- SharedPreferences file: `smart_keyboard_prefs`
- Properties: `webhookUrl`, `inputFieldName` (default: `"text"`), `outputFieldPath` (default: `"result"`), `customHeaders` (default: `"Content-Type: application/json"`), `timeoutSeconds` (default: `30`), `buttonPositionY` (default: `-1` meaning center screen)
- `getWebhookConfig()` parses the multi-line header string into a `Map<String, String>` by splitting on newlines and the first colon in each line
- Uses `apply()` (async) for all writes — not `commit()` (sync)

### 9.2 WebhookClient.kt

**What:** HTTP client implementing the `TextProcessor` interface.

**Why:** The `TextProcessor` interface makes the webhook backend swappable. Could be replaced with a mock for testing, a local LLM, or a different API client.

**How:**

```kotlin
interface TextProcessor {
    suspend fun processText(text: String): ProcessResult
}

sealed class ProcessResult {
    data class Success(val text: String) : ProcessResult()
    data class Error(val message: String) : ProcessResult()
}

class WebhookClient(private val prefsManager: PrefsManager) : TextProcessor {
    // OkHttpClient with lazy creation + caching
    // processText() runs on Dispatchers.IO
    // navigateJsonPath() for dot-notation traversal
}
```

**Key details:**
- **OkHttpClient caching:** A single `OkHttpClient` instance is reused. It's only recreated when the timeout value changes (`lastTimeout` tracking).
- **Request format:** JSON body with a single field: `{ "[inputFieldName]": "[text]" }`
- **Response parsing:** `navigateJsonPath()` splits the path on `.`, then traverses the JSON tree. Integer segments index into `JSONArray`, string segments access `JSONObject` keys.
- **Coroutines:** The entire `processText()` body runs in `withContext(Dispatchers.IO)` — network call never blocks the main thread.
- **Error handling:** Five specific catch blocks:
  - `SocketTimeoutException` → "Request timed out after Xs"
  - `MalformedURLException` → "Invalid webhook URL"
  - `IOException` → "Network error: [message]"
  - `JSONException` → "Invalid JSON response"
  - `Exception` → "Unexpected error: [message]"
- **Fallback:** If `navigateJsonPath()` returns null (path not found), the raw response body is returned as the success text.

### 9.3 OverlayManager.kt

**What:** Manages the floating button overlay and response popup lifecycle.

**Why:** Encapsulates all WindowManager operations, touch handling, and state management in one place. The service doesn't need to know about views, layouts, or touch events.

**How:**

```kotlin
interface OverlayActionListener {
    fun onWebhookButtonTapped()
    fun onResponseAccepted(newText: String)
    fun onResponseRejected()
    fun onResponseCopied(text: String)
}

class OverlayManager(
    private val context: Context,
    private val prefsManager: PrefsManager,
    private val listener: OverlayActionListener
) {
    // showButton() — creates and adds floating button to WindowManager
    // removeOverlay() — removes button + popup
    // setLoadingState() / setIdleState() / setErrorState()
    // showResponse() — hides button, creates ResponsePopup
    // setupTouchListener() — drag + tap detection
}
```

**Key details:**
- **Floating button:** 56dp `FrameLayout` with dark oval background (`bg_floating_button`, fill color `bg_card` #1E1E1E), `ImageView` showing `ic_launcher_foreground` (booboo mascot) with `CENTER_CROP` scaling, and a hidden `ProgressBar`.
- **Window type:** `TYPE_ACCESSIBILITY_OVERLAY` — can only be used by accessibility services. No runtime permission needed (unlike `TYPE_APPLICATION_OVERLAY` which requires `SYSTEM_ALERT_WINDOW`).
- **Window flags:** `FLAG_NOT_FOCUSABLE` — the overlay doesn't steal focus from the underlying app.
- **Positioning:** `Gravity.END | Gravity.TOP` with a Y offset. Default Y = screen height / 2 (vertical center). Saved Y is loaded from PrefsManager.
- **Tap vs. drag:** `totalMoveDistance` accumulates all movement during a touch. If total < 10dp on ACTION_UP → it's a tap. Otherwise → it's a drag, and the new Y position is saved.
- **clipToOutline = true:** Clips the ImageView content to the oval background shape, ensuring the mascot icon doesn't overflow the button bounds.
- **State machine:**
  - **Idle:** Icon visible, ProgressBar gone, default background
  - **Loading:** Icon gone, ProgressBar visible, `isProcessing = true`
  - **Error:** Icon visible, ProgressBar gone, background tinted red (#FF5252), auto-reset to idle after 1 second via `Handler.postDelayed()`
  - **Response:** Button hidden entirely, ResponsePopup shown
- **Response flow:** `showResponse()` hides the button, creates a new `ResponsePopup` with callbacks that delegate to `OverlayActionListener`, then shows the popup. When the popup is dismissed, `onPopupDismissed()` re-shows the button and resets to idle.

### 9.4 ResponsePopup.kt

**What:** The overlay popup that shows the webhook response.

**Why:** Built entirely in code (no XML layout) because it's an overlay displayed via WindowManager — it cannot use `setContentView()` or inflate from the service context reliably. Programmatic construction gives full control.

**How:**

```kotlin
class ResponsePopup(
    private val context: Context,
    private val windowManager: WindowManager,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onAccept(responseText: String)
        fun onReject()
        fun onCopy(responseText: String)
    }
    // show() — creates dim + popup views
    // dismiss() — removes both from WindowManager
    // buildPopupLayout() — constructs the card
    // buildScrollableText() — scrollable text area with max height
    // buildButton() — styled action button
}
```

**Key details:**
- **Two overlay layers:**
  1. **Dim layer:** Full-screen `View` with `#CC000000` (80% black). Clicking it calls `onReject()` + `dismiss()`.
  2. **Popup card:** Centered, 85% screen width, `WRAP_CONTENT` height, `bg_popup` background (dark card #1E1E1E with 20dp rounded corners).
- **Popup layout (top to bottom):**
  1. Title: "✨ booboo" (white, bold, 18sp)
  2. "Original:" label (dimmed gray #5A5A5A, 13sp)
  3. Original text (gray #9E9E9E text on dark #1A1A1A background, 14sp, scrollable, max 150dp)
  4. "Suggestion:" label (lime #AAFF00, 13sp)
  5. Response text (white #F0F0F0 text on dark green #1A2A00 background, 14sp, scrollable, max 150dp)
  6. Button row: Reject (#2E2E2E, white text) | Copy (#2A2A2A, white text) | Accept (#AAFF00, dark #121212 text)
- **ScrollView max height:** The `post {}` block measures the ScrollView after layout. If it exceeds 150dp, the height is clamped. This prevents very long texts from making the popup taller than the screen.
- **Button styling:** `GradientDrawable` with 12dp corner radius. `isAllCaps = false` to prevent Android's default uppercase transformation.
- **Both layers use `TYPE_ACCESSIBILITY_OVERLAY`** with `FLAG_NOT_FOCUSABLE`.

### 9.5 SmartAccessibilityService.kt

**What:** The core service that bridges Android's Accessibility API with the overlay and webhook components.

**Why:** The Accessibility Service is the only way to (a) read text from input fields in other apps, (b) replace text in those fields, and (c) display `TYPE_ACCESSIBILITY_OVERLAY` windows without additional permissions.

**How:**

```kotlin
class SmartAccessibilityService : AccessibilityService(), OverlayActionListener {
    private var overlayManager: OverlayManager? = null
    private var textProcessor: TextProcessor? = null
    private var prefsManager: PrefsManager? = null
    private var currentFocusedNode: AccessibilityNodeInfo? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // ...
}
```

**Key details:**
- **Lifecycle:**
  - `onServiceConnected()`: Initializes PrefsManager, WebhookClient, OverlayManager, and shows the floating button.
  - `onDestroy()`: Cancels the coroutine scope, removes the overlay, nulls the focused node.
- **Event handling:** Only `TYPE_VIEW_FOCUSED` events are tracked. When a focused view is editable (`source.isEditable`), its `AccessibilityNodeInfo` is stored as `currentFocusedNode`.
- **Dual text-reading strategy:**
  1. **Primary:** `rootInActiveWindow?.findFocus(FOCUS_INPUT)` — queries the current window for the focused input. Most reliable, gives real-time state.
  2. **Fallback:** `currentFocusedNode?.text` — uses the last event-tracked node. Needed when `findFocus()` returns null (some apps, some race conditions).
- **Text replacement:** `node.performAction(ACTION_SET_TEXT, bundle)` where the bundle contains `ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE`. This replaces the entire field content. If it fails (some apps block this), a toast tells the user to use Copy instead.
- **Coroutine scope:** `SupervisorJob()` ensures one failed coroutine doesn't cancel the scope. `Dispatchers.Main.immediate` means UI callbacks execute synchronously when already on the main thread (no unnecessary re-dispatch).
- **OverlayActionListener implementation:**
  - `onWebhookButtonTapped()`: Validates text → sets loading state → launches coroutine → processes text → shows response or error
  - `onResponseAccepted(newText)`: Calls `replaceText(newText)`
  - `onResponseRejected()`: No-op (popup already dismissed)
  - `onResponseCopied(text)`: Copies to clipboard with label "booboo"

### 9.6 MainActivity.kt

**What:** The settings screen where the user configures their webhook and enables the service.

**Why:** Provides a UI for the five webhook settings, service status indicator, connection tester, and a button to navigate to Android's Accessibility Settings.

**How:**

```kotlin
class MainActivity : AppCompatActivity() {
    private lateinit var prefsManager: PrefsManager
    // Views bound via findViewById
    // loadSettings(), saveSettings(), testConnection()
    // updateServiceStatus() — checks AccessibilityManager
}
```

**Key details:**
- **Layout:** `activity_main.xml` — `ScrollView` > `LinearLayout` with four sections:
  1. Header (icon badge + title + subtitle)
  2. Service Status Card (status badge + enable button)
  3. Webhook Settings Card (5 inputs + Test/Save buttons)
  4. Android 13+ Setup Card (instructions + Samsung warning)
- **`saveSettings()`:** Validates URL (must start with `http://` or `https://`), normalizes timeout (must be > 0, default 30), saves all fields to PrefsManager. Returns `Boolean` for chaining with `testConnection()`.
- **`testConnection()`:** Calls `saveSettings()` first (returns early if validation fails). Creates a temporary `WebhookClient`, sends `"test"` as input text, shows result via Snackbar.
- **`updateServiceStatus()`:** Called in `onResume()`. Queries `AccessibilityManager.getEnabledAccessibilityServiceList(FEEDBACK_GENERIC)`, checks if our service name is in the list. Updates the badge text, text color, and background drawable accordingly.
- **Snackbar:** Used instead of Toast for richer feedback. Error Snackbars are tinted red (`accent_error`).

---

## 10. UI & Design System

### Color Palette

| Token | Hex | Usage |
|---|---|---|
| `bg_primary` | `#121212` | App background, status bar, navigation bar |
| `bg_surface` | `#1A1A1A` | Secondary surfaces |
| `bg_card` | `#1E1E1E` | Card backgrounds, floating button background |
| `bg_input` | `#161616` | Text input field backgrounds |
| `bg_input_stroke` | `#2E2E2E` | Input borders, dividers |
| `accent_primary` | `#AAFF00` | Lime — primary buttons, labels, Accept button, suggestion label |
| `accent_primary_dim` | `#1A2A00` | Dim lime — suggestion text background, secondary button fill |
| `accent_secondary` | `#C8FF40` | Lighter lime (theme secondary) |
| `accent_secondary_dim` | `#1A2800` | Dim lighter lime |
| `accent_success` | `#66FF66` | Service enabled badge text |
| `accent_success_dim` | `#0A2A0A` | Service enabled badge background |
| `accent_error` | `#FF5252` | Service disabled badge, error Snackbar, error button flash |
| `accent_error_dim` | `#2A0A0A` | Service disabled badge background |
| `accent_warning` | `#FFD740` | Samsung warning label |
| `text_primary` | `#F0F0F0` | Primary text, response text in popup |
| `text_secondary` | `#9E9E9E` | Labels, original text in popup, secondary content |
| `text_dimmed` | `#5A5A5A` | Hints, "Original:" label in popup, subtitle |
| `overlay_dim` | `#CC000000` | Popup background dim (80% black) |

### Design Philosophy

- **Dark gray base + lime accent:** High contrast, modern look, easy on the eyes for a utility app
- **No Material Design 3:** Deliberately uses custom XML drawables for buttons, cards, and inputs instead of Material components. This gives pixel-perfect control over the look.
- **Programmatic popup UI:** The ResponsePopup is built entirely in code to avoid XML inflation issues in accessibility service contexts
- **Consistent corner radii:** 20dp for cards/popup, 14dp for buttons/inputs, 12dp for text areas and status badges, 16dp for header icon
- **1dp borders:** Subtle stroke on inputs, status badges, and warning card for depth without heaviness

### App Icon

The app icon is the **booboo mascot** — an orange masked character converted from `docs/masked-svgrepo-com.svg` to Android vector drawables:
- **Foreground:** `ic_launcher_foreground.xml` — full character vector (488x488 viewport, scales into the 108dp adaptive icon canvas)
- **Background:** `ic_launcher_background.xml` — solid orange `#F7910B` that blends seamlessly with the character body
- **Adaptive icon:** Defined in `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`
- **Floating button:** Also uses `ic_launcher_foreground` with `CENTER_CROP` scaling on a dark oval background

---

## 11. Data Flow & State Machine

### Button State Machine

```
                    ┌──────────┐
         ┌─────────│   IDLE   │◄─────────────────────┐
         │         └────┬─────┘                       │
         │              │ tap                          │
         │              ▼                              │
         │         ┌──────────┐                        │
         │         │ LOADING  │                        │
         │         └────┬─────┘                        │
         │              │                              │
         │     ┌────────┴────────┐                     │
         │     │ success         │ error               │
         │     ▼                 ▼                     │
         │ ┌──────────┐    ┌──────────┐                │
         │ │ RESPONSE │    │  ERROR   │── 1s delay ────┘
         │ │ (popup)  │    └──────────┘
         │ └────┬─────┘
         │      │ accept/reject/copy
         └──────┘
```

### Data Persistence

```
SharedPreferences ("smart_keyboard_prefs")
├── webhook_url: String
├── input_field_name: String (default: "text")
├── output_field_path: String (default: "result")
├── custom_headers: String (default: "Content-Type: application/json")
├── timeout_seconds: Int (default: 30)
└── button_position_y: Int (default: -1 → center of screen)
```

---

## 12. Android Resource Files

### Drawables (13 files)

| File | Shape | Fill | Corner Radius | Stroke | Used By |
|---|---|---|---|---|---|
| `ic_launcher_foreground.xml` | Complex vector | Multi-color | — | — | Adaptive icon, floating button icon |
| `ic_launcher_background.xml` | Rectangle | `#F7910B` | — | — | Adaptive icon background |
| `ic_magic.xml` | Vector path | `#121212` | — | — | Header icon in settings screen |
| `bg_floating_button.xml` | Oval | `bg_card` (#1E1E1E) | — | — | Floating overlay button |
| `bg_popup.xml` | Rectangle | `bg_card` | 20dp | — | Response popup card |
| `bg_card.xml` | Rectangle | `bg_card` | 20dp | — | Settings screen cards |
| `bg_input.xml` | Rectangle | `bg_input` | 14dp | 1dp `bg_input_stroke` | Text input fields |
| `bg_btn_primary.xml` | Rectangle | `accent_primary` | 14dp | — | Save, Enable buttons |
| `bg_btn_secondary.xml` | Rectangle | `accent_primary_dim` | 14dp | 1dp `accent_primary` | Test button |
| `bg_header_icon.xml` | Rectangle | `accent_primary_dim` | 16dp | — | Header icon badge |
| `bg_status_enabled.xml` | Rectangle | `accent_success_dim` | 12dp | 1dp `accent_success` | Service enabled badge |
| `bg_status_disabled.xml` | Rectangle | `accent_error_dim` | 12dp | 1dp `accent_error` | Service disabled badge |
| `bg_warning_card.xml` | Rectangle | `#1AFECA57` | 14dp | 1dp `#33FECA57` | Samsung warning card |

### Layout

**`activity_main.xml`** — Single layout file. `ScrollView` > `LinearLayout` (vertical). Four sections:

1. **Header:** Horizontal LinearLayout with 52dp icon badge (FrameLayout + ImageView) and title/subtitle TextViews
2. **Service Status Card:** Vertical LinearLayout with status badge (TextView, dynamic background swap) and enable button
3. **Webhook Settings Card:** Vertical LinearLayout with 5 labeled input groups (uppercase labels + EditTexts) and a Test/Save button row
4. **Setup Card:** Instructions for Android 13+ restricted settings, Samsung Auto Blocker warning

### Values

- **`colors.xml`:** 18 color resources defining the full palette
- **`strings.xml`:** 26 string resources (app name, labels, hints, toast messages, instructions)
- **`themes.xml`:** Single `AppTheme` extending `Theme.MaterialComponents.DayNight.NoActionBar` with dark status/navigation bars

### XML

- **`accessibility_service_config.xml`:** Accessibility service configuration
  - Events: `typeViewFocused | typeViewTextChanged | typeWindowStateChanged`
  - Feedback type: `feedbackGeneric`
  - Flags: `flagDefault | flagRetrieveInteractiveWindows | flagReportViewIds`
  - `canRetrieveWindowContent="true"`, `canPerformGestures="false"`
  - Notification timeout: 100ms

---

## 13. Build System

### Gradle Structure

```
Root build.gradle.kts
├── AGP 8.7.3 (com.android.application)
├── Kotlin 2.0.21 (org.jetbrains.kotlin.android)

App build.gradle.kts
├── Namespace: com.ilinxa.smartkeyboard
├── compileSdk: 35
├── minSdk: 28
├── targetSdk: 35
├── Java 17 (source + target compatibility)
├── Dependencies:
│   ├── okhttp:4.12.0
│   ├── kotlinx-coroutines-android:1.9.0
│   ├── material:1.12.0
│   └── lifecycle-runtime-ktx:2.10.0
```

### Gradle Properties

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
org.gradle.java.home=C:\\Program Files\\Eclipse Adoptium\\jdk-17.0.17.10-hotspot
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

### ProGuard Rules

```
# OkHttp + Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# Kotlin Coroutines
-dontwarn kotlinx.coroutines.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
```

### Build Commands

```bash
# Debug APK
./gradlew assembleDebug

# Output location
app/build/outputs/apk/debug/app-debug.apk

# Install via ADB
adb install app/build/outputs/apk/debug/app-debug.apk
```

---

## 14. Installation & Setup

### Via ADB (Recommended)

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

ADB installation bypasses Android 13+ restricted settings — the accessibility service can be enabled immediately.

### Via File Manager (Sideload)

1. Transfer APK to device
2. Open and install
3. Try to enable the Accessibility Service (it gets blocked on Android 13+)
4. Go to **Settings > Apps > booboo > three-dot menu > Allow restricted settings**
5. Authenticate with PIN/fingerprint
6. Return to Accessibility Settings and enable

### Samsung One UI 6+

Disable Auto Blocker first: **Settings > Security > Auto Blocker > Off**

### First-Time Setup

1. Open booboo app
2. Enter your webhook endpoint URL
3. Configure field names, headers, and timeout as needed
4. Tap **Save Settings**
5. Tap **Test Connection** to verify
6. Tap **Enable Accessibility Service** → toggle booboo on in Android Settings
7. The floating button (booboo mascot) appears on the right edge of the screen
8. Open any app with a text field and tap the button

---

## 15. Configuration Guide

### Settings Fields

| Field | Description | Default | Example |
|---|---|---|---|
| **Endpoint URL** | Full URL of your webhook (`http://` or `https://`) | *(empty)* | `https://api.openai.com/v1/chat/completions` |
| **Request Field Name** | JSON key for the input text in the POST body | `text` | `prompt` |
| **Response Field Path** | Dot-notation path to extract from the JSON response | `result` | `choices.0.message.content` |
| **Custom Headers** | One per line, `Key: Value` format | `Content-Type: application/json` | `Authorization: Bearer sk-...` |
| **Timeout** | Request timeout in seconds | `30` | `60` |

### Example: OpenAI-compatible Endpoint

```
Endpoint URL:        https://api.example.com/v1/chat/completions
Request Field Name:  prompt
Response Field Path: choices.0.message.content
Custom Headers:      Content-Type: application/json
                     Authorization: Bearer sk-your-key-here
Timeout:             60
```

### Example: Simple Webhook (n8n, Make)

```
Endpoint URL:        https://your-n8n.example.com/webhook/abc123
Request Field Name:  text
Response Field Path: result
Custom Headers:      Content-Type: application/json
Timeout:             30
```

### Emulator Note

Use `http://10.0.2.2:<port>` to reach your host machine from the Android emulator.

### How the JSON Path Works

Given a response:
```json
{
  "choices": [
    {
      "message": {
        "content": "Hello world"
      }
    }
  ]
}
```

The path `choices.0.message.content` traverses:
1. `choices` → JSONObject key → JSONArray
2. `0` → integer → first element of the array → JSONObject
3. `message` → JSONObject key → JSONObject
4. `content` → JSONObject key → `"Hello world"`

If the path doesn't resolve, the raw response body is returned as fallback.

---

## 16. Edge Cases & Error Handling

| Scenario | What Happens | Where Handled |
|---|---|---|
| No text field focused | Toast: "Tap a text field first" | `SmartAccessibilityService.onWebhookButtonTapped()` — `getCurrentText()` returns null |
| Empty text field | Toast: "Type something first" | `SmartAccessibilityService.onWebhookButtonTapped()` — text is blank |
| Invalid webhook URL (no http/https) | Toast: "Invalid webhook URL" | `WebhookClient.processText()` — URL validation |
| Webhook timeout | Toast: "Request timed out after Xs" | `WebhookClient` — `SocketTimeoutException` catch |
| Network unreachable | Toast: "Network error: [message]" | `WebhookClient` — `IOException` catch |
| HTTP error (4xx, 5xx) | Toast: "HTTP [code]: [body]" | `WebhookClient` — `!response.isSuccessful` |
| Invalid JSON response | Toast: "Invalid JSON response" | `WebhookClient` — `JSONException` catch |
| Response field path not found | Falls back to raw response body | `navigateJsonPath()` returns null → `Success(responseBody)` |
| Target app blocks text replacement | Toast: "Couldn't replace text — use Copy instead" | `SmartAccessibilityService.onResponseAccepted()` — `replaceText()` returns false |
| Rapid button taps | Debounced — `isProcessing` prevents re-entry | `OverlayManager.setupTouchListener()` — checks `isProcessing` flag |
| Button drag vs. tap | 10dp threshold distinguishes | `OverlayManager.setupTouchListener()` — `totalMoveDistance` comparison |
| Service killed by OS | Overlay removed. User re-enables from settings. | `onDestroy()` cleans up everything |
| `findFocus()` returns null | Falls back to event-tracked node | `getCurrentText()` — null check on primary, then fallback |
| WindowManager IllegalArgumentException | Silently caught | `removeOverlay()`, `dismiss()`, `updateViewLayout()` — all wrapped in try/catch |

---

## 17. Security & Privacy

### What booboo Does

- Reads text from the **currently focused** input field (and only when the user taps the button)
- Sends that text to the **user-configured** webhook endpoint
- Displays the response in an overlay
- Optionally replaces the text or copies to clipboard

### What booboo Does NOT Do

- Does **not** log keystrokes
- Does **not** read notifications
- Does **not** access any data beyond the focused input field
- Does **not** store any text content (only webhook configuration)
- Does **not** have camera, contacts, storage, or location permissions
- Does **not** phone home or include analytics/telemetry
- Does **not** access any apps' data except through the focused input node

### Accessibility Service Scope

The config explicitly limits the service:
- Events tracked: `typeViewFocused`, `typeViewTextChanged`, `typeWindowStateChanged`
- `canPerformGestures="false"` — cannot simulate taps or swipes
- `canRetrieveWindowContent="true"` — needed to read text fields
- Flags: `flagRetrieveInteractiveWindows` — needed for cross-app text access

### Data Flow

```
User's text → HTTPS POST → User's configured endpoint
             (only when button is tapped)
             (only the focused field's text)
```

The user controls what endpoint receives their text. booboo is a pipe, not a destination.

---

## 18. Developer Guide

### Prerequisites

- Android SDK with build-tools for API 35
- JDK 17+ (project uses Eclipse Adoptium 17.0.17)
- Android Studio (optional but recommended)

### Building

```bash
cd D:\AndroidStudioProjects\MyApplication3
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### Project Conventions

- **No singletons.** All dependencies are passed through constructors.
- **No static references.** Components communicate through interfaces.
- **Coroutines for async.** `Dispatchers.IO` for network, `Dispatchers.Main.immediate` for UI callbacks.
- **Sealed classes for results.** `ProcessResult.Success` / `ProcessResult.Error`.
- **Data classes for config.** `WebhookConfig` is an immutable snapshot.
- **Programmatic overlay UI.** `ResponsePopup` is built in code, not XML.
- **XML layout only for the settings screen** (`activity_main.xml`).

### Adding a New Text Processor

To replace or add an alternative to the webhook client:

1. Implement the `TextProcessor` interface:

```kotlin
class MyProcessor : TextProcessor {
    override suspend fun processText(text: String): ProcessResult {
        // Your logic here
        return ProcessResult.Success("processed text")
    }
}
```

2. Instantiate it in `SmartAccessibilityService.onServiceConnected()`:

```kotlin
textProcessor = MyProcessor()
```

That's it. The rest of the pipeline (overlay, popup, text replacement) is unchanged.

### Adding a New Overlay Action

To add a fourth button to the response popup (e.g., "Edit"):

1. Add a new callback to `ResponsePopup.Callbacks`:

```kotlin
interface Callbacks {
    fun onAccept(responseText: String)
    fun onReject()
    fun onCopy(responseText: String)
    fun onEdit(responseText: String)  // new
}
```

2. Add a new method to `OverlayActionListener`:

```kotlin
interface OverlayActionListener {
    // ...
    fun onResponseEdited(text: String)  // new
}
```

3. Build the button in `ResponsePopup.buildPopupLayout()` and wire it.

4. Handle it in `SmartAccessibilityService`.

### Modifying the Webhook Request Format

The request body is built in `WebhookClient.processText()`:

```kotlin
val jsonBody = JSONObject().put(config.inputFieldName, text).toString()
```

To add more fields:

```kotlin
val jsonBody = JSONObject().apply {
    put(config.inputFieldName, text)
    put("model", "gpt-4")
    put("temperature", 0.7)
}.toString()
```

### Changing the Floating Button Icon

The icon is set in `OverlayManager.showButton()`:

```kotlin
iconView = ImageView(context).apply {
    setImageResource(R.drawable.ic_launcher_foreground)
    scaleType = ImageView.ScaleType.CENTER_CROP
    // ...
}
```

Replace `R.drawable.ic_launcher_foreground` with any drawable resource.

### Changing the Button Background

Edit `res/drawable/bg_floating_button.xml`:

```xml
<shape android:shape="oval">
    <solid android:color="@color/bg_card" />
    <size android:width="56dp" android:height="56dp" />
</shape>
```

Change the color, add a stroke, or modify the size.

### Changing the Color Scheme

1. Edit `res/values/colors.xml` — update the palette
2. Drawables reference color resources, so they update automatically
3. `ResponsePopup.kt` has some hardcoded hex colors (popup layout) — update those manually:
   - `#5A5A5A` (Original label)
   - `#9E9E9E` (Original text)
   - `#1A1A1A` (Original text background)
   - `#AAFF00` (Suggestion label)
   - `#F0F0F0` (Suggestion text)
   - `#1A2A00` (Suggestion text background)
   - `#2E2E2E` (Reject button)
   - `#2A2A2A` (Copy button)
   - `#AAFF00` (Accept button)
   - `#121212` (Accept button text)
   - `#CC000000` (Dim overlay)

### Testing on Emulator

1. Start an emulator: `emulator -avd Pixel_9a_API_35`
2. Install: `adb install app/build/outputs/apk/debug/app-debug.apk`
3. Open booboo, configure a webhook
4. Enable the Accessibility Service
5. Open any app with a text field (e.g., Messages, Chrome)
6. Type something, then tap the floating button

**Emulator network tip:** Use `http://10.0.2.2:<port>` to reach your host machine's localhost.

### Key Files to Know

| If you want to... | Edit this file |
|---|---|
| Change webhook behavior | `WebhookClient.kt` |
| Change overlay button appearance/behavior | `OverlayManager.kt` |
| Change popup appearance | `ResponsePopup.kt` |
| Change settings screen | `MainActivity.kt` + `activity_main.xml` |
| Change persistence | `PrefsManager.kt` |
| Change accessibility behavior | `SmartAccessibilityService.kt` + `accessibility_service_config.xml` |
| Change colors | `colors.xml` + hardcoded hex in `ResponsePopup.kt` |
| Change strings | `strings.xml` |
| Change app icon | `ic_launcher_foreground.xml` + `ic_launcher_background.xml` |
| Change ProGuard rules | `proguard-rules.pro` |

---

## 19. Permissions Deep Dive

### Manifest Permissions

| Permission | Declared | Required at Runtime | Why |
|---|---|---|---|
| `INTERNET` | Yes | No (auto-granted) | Send HTTP POST to webhook endpoint |
| `SYSTEM_ALERT_WINDOW` | Yes | No (not needed) | Declared as fallback. Our overlays use `TYPE_ACCESSIBILITY_OVERLAY` which doesn't require this permission. |

### Accessibility Service

The accessibility service is not a "permission" in the traditional sense — it's a system service that the user explicitly enables in Settings. It provides:

- **`canRetrieveWindowContent`:** Read the content of the focused window, including text fields
- **`findFocus(FOCUS_INPUT)`:** Find the currently focused input node
- **`ACTION_SET_TEXT`:** Replace text in an input field
- **`TYPE_ACCESSIBILITY_OVERLAY`:** Display overlay windows without `SYSTEM_ALERT_WINDOW`

### What We Don't Request

- No `CAMERA`
- No `READ_CONTACTS`
- No `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE`
- No `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`
- No `RECORD_AUDIO`
- No `READ_PHONE_STATE`
- No `RECEIVE_SMS` / `READ_SMS`
- No `POST_NOTIFICATIONS` (API 33+)

---

## 20. Design Decisions — Why We Did It This Way

### Why `TYPE_ACCESSIBILITY_OVERLAY` instead of `TYPE_APPLICATION_OVERLAY`?

`TYPE_APPLICATION_OVERLAY` requires the `SYSTEM_ALERT_WINDOW` permission, which on Android 11+ requires the user to manually grant it in Settings > Apps > Special Access > Display over other apps. This is an extra setup step and often confuses users.

`TYPE_ACCESSIBILITY_OVERLAY` is available to any accessibility service. Since we already need the Accessibility Service for text reading/writing, using its overlay type is free — no additional permissions or setup.

### Why callback interfaces instead of LiveData/Flow/EventBus?

The component graph is small and linear: Service → OverlayManager → ResponsePopup. Callback interfaces are:
- Explicit (you can read the interface to see all possible interactions)
- Compile-time checked (missing implementations are build errors)
- Zero overhead (no reactive framework, no lifecycle management)
- Easy to trace (click through to the implementation)

### Why OkHttp directly instead of Retrofit?

We make exactly one type of HTTP request: POST JSON, read JSON response. Retrofit's annotation processing, converter factories, and call adapters are overkill. OkHttp gives us everything we need in ~20 lines.

### Why programmatic UI for the popup instead of XML?

The ResponsePopup is displayed via WindowManager from an accessibility service. Inflating XML layouts in a service context can be unreliable — the service context doesn't always resolve themes and styles correctly. Building the UI programmatically gives us full control and zero inflation issues.

### Why `SupervisorJob()` in the coroutine scope?

A `SupervisorJob` ensures that if one coroutine fails (e.g., a network error), it doesn't cancel the entire scope. Without it, a single failed webhook call would kill the scope and prevent future calls.

### Why `Dispatchers.Main.immediate` instead of `Dispatchers.Main`?

`Main.immediate` executes immediately if already on the main thread, without re-dispatching. This means when `processText()` completes on `Dispatchers.IO` and returns to the main thread, the UI update (showing the popup) happens synchronously. `Dispatchers.Main` would post to the main thread's message queue, adding a frame of delay.

### Why `findFocus()` + event-tracked node as dual strategy?

`findFocus(FOCUS_INPUT)` is the most reliable way to get the current input field, but it can return null in edge cases (the window hasn't fully loaded, the focus changed during the query, etc.). The event-tracked `currentFocusedNode` is a fallback that captures the last known focused editable field. Together, they cover 99%+ of cases.

### Why AGP 8.7.3 instead of 9.x?

AGP 9.x introduces breaking changes (new DSL, changed defaults, removed APIs). AGP 8.7.3 is the latest stable 8.x release and works with our Gradle 8.11.1 + Kotlin 2.0.21 stack without issues. There's no feature in AGP 9.x that we need.

### Why no version catalog?

Version catalogs (`libs.versions.toml`) are great for multi-module projects. We have a single module with 4 dependencies. Declaring them directly in `build.gradle.kts` is simpler, more readable, and doesn't add an indirection layer.

### Why SharedPreferences instead of DataStore/Room?

We store 6 key-value pairs. SharedPreferences is built into Android, requires zero dependencies, and handles our use case perfectly. Room would require schema definitions, migration handling, and a compile-time annotation processor for what amounts to 6 strings and 2 integers. DataStore is a fine option but adds a dependency for marginal benefit.

### Why dark gray + lime color scheme?

- **Dark gray base:** Reduces visual noise when the overlay appears on top of other apps. A bright overlay would be jarring.
- **Lime accent:** High contrast against dark gray. Immediately draws the eye to interactive elements (buttons, labels). Distinct from the blue/purple/green that most apps use, so the overlay clearly stands apart from the underlying app.

### Why a single floating button instead of a notification/quick tile?

- **Immediacy:** A floating button is always one tap away, anywhere on screen. A notification requires pulling down the shade. A quick tile requires two swipes.
- **Context:** The button overlays the current app, so the user doesn't lose context. Notifications switch the view.
- **Draggable:** The user positions the button where it doesn't obstruct their workflow. Fixed UI elements can't adapt to individual preferences.

---

*This document reflects the actual implementation as of April 2026. All code references, file paths, class names, method signatures, and behaviors described here are verified against the current source code.*
