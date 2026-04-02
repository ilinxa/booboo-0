# Smart Keyboard — Implementation Plan

## Context

Building a greenfield Android app ("Smart Keyboard") that adds a floating overlay button on screen. When tapped, it reads focused text input via Accessibility Service, sends it to a user-configured webhook, and offers to replace the text with the response. Personal-use sideloaded app — no Play Store, no analytics, no accounts.

The existing `translator_PROJECT_PLAN.md` is a solid spec. This plan refines it with:
1. **Version corrections** verified against official sources (April 2026)
2. **Modularity improvements** — split god objects, use interfaces for clean seams
3. **Gap fixes** — missing dependency, edge cases, UI detail specs

---

## Improvements Over Original Plan

| Issue | Original | Improved |
|-------|----------|----------|
| OverlayManager | Handles button + popup (god object) | Split → `OverlayManager` (button) + `ResponsePopup` (popup) |
| Service communication | `companion object { var instance }` static ref | `OverlayActionListener` callback interface |
| Text processing | Tightly coupled to WebhookClient | `TextProcessor` interface — swappable |
| Config access | Individual SharedPreferences getters | `WebhookConfig` data class for atomic reads |
| Coroutines | 1.8.1 (outdated) | 1.9.0 (latest safe for Kotlin 2.0.x) |
| Missing dependency | No lifecycle-ktx | Add `lifecycle-runtime-ktx:2.10.0` for `lifecycleScope` |

---

## Verified Tech Stack (April 2026)

| Component | Version | Verified Against |
|-----------|---------|-----------------|
| AGP | 8.7.3 | [AGP releases](https://developer.android.com/build/releases/gradle-plugin) — stable 8.x, avoids AGP 9.x breaking changes |
| Kotlin | 2.0.21 | [Kotlin releases](https://kotlinlang.org/docs/releases.html) — compatible with AGP 8.7.x |
| Gradle | 8.11.1 | [Gradle compatibility](https://developer.android.com/build/releases/gradle-plugin#updating-gradle) — works with AGP 8.7.x (requires 8.9+) |
| OkHttp | 4.12.0 | [OkHttp changelog](https://square.github.io/okhttp/) — stable; 5.x has breaking API changes |
| Coroutines | **1.9.0** | [GitHub releases](https://github.com/Kotlin/kotlinx.coroutines/releases) — confirmed exists, released Sep 2024 |
| Material Components | 1.12.0 | [GitHub releases](https://github.com/material-components/material-components-android/releases) — stable |
| Lifecycle Runtime KTX | **2.10.0** | [AndroidX releases](https://developer.android.com/jetpack/androidx/releases/lifecycle) — needed for `lifecycleScope` |
| compileSdk / targetSdk | 35 | Android 15 — required for Play compliance since Aug 2025 |
| minSdk | 28 | Android 9.0 — needed for reliable `findFocus()` and window tracking |

**Key version rationale:**
- AGP 8.7.3 over 9.x: AGP 9.0 introduced built-in Kotlin support and breaking DSL changes. Not worth the migration complexity for a personal app.
- OkHttp 4.12.0 over 5.x: 5.x dropped Kotlin Multiplatform, changed timeout API to Duration-based, and renamed MockWebServer package. Breaking changes with no benefit for this project.
- Coroutines 1.9.0 over 1.10.x: 1.10.x targets Kotlin 2.1.x. 1.9.0 is the latest release compatible with Kotlin 2.0.x.

---

## Final Architecture (6 Kotlin Files)

```
com/ilinxa/smartkeyboard/
├── PrefsManager.kt              — SharedPreferences + WebhookConfig data class
├── WebhookClient.kt             — TextProcessor interface + OkHttp implementation
├── ResponsePopup.kt             — Popup overlay UI (Accept/Copy/Reject)  [NEW]
├── OverlayManager.kt            — Floating button + OverlayActionListener interface
├── SmartAccessibilityService.kt — Core service, implements OverlayActionListener
└── MainActivity.kt              — Settings UI
```

### Dependency Graph (strict — build order follows this)
```
PrefsManager              ← depends on: nothing
WebhookClient             ← depends on: PrefsManager
ResponsePopup             ← depends on: nothing (receives callbacks)
OverlayManager            ← depends on: PrefsManager, ResponsePopup
SmartAccessibilityService ← depends on: all above, implements OverlayActionListener
MainActivity              ← depends on: PrefsManager, WebhookClient
```

### Key Interfaces & Data Classes

**`WebhookConfig`** (in PrefsManager.kt) — bundles all webhook settings for atomic reads:
```kotlin
data class WebhookConfig(
    val url: String,
    val inputFieldName: String,
    val outputFieldPath: String,
    val headers: Map<String, String>,
    val timeoutSeconds: Int
)
```

**`TextProcessor` + `ProcessResult`** (in WebhookClient.kt) — abstraction for text processing:
```kotlin
interface TextProcessor {
    suspend fun processText(text: String): ProcessResult
}
sealed class ProcessResult {
    data class Success(val text: String) : ProcessResult()
    data class Error(val message: String) : ProcessResult()
}
```

**`OverlayActionListener`** (in OverlayManager.kt) — service↔overlay communication:
```kotlin
interface OverlayActionListener {
    fun onWebhookButtonTapped()
    fun onResponseAccepted(newText: String)
    fun onResponseRejected()
    fun onResponseCopied(text: String)
}
```

**`ResponsePopup.Callbacks`** (in ResponsePopup.kt) — popup↔overlay communication:
```kotlin
interface Callbacks {
    fun onAccept(responseText: String)
    fun onReject()
    fun onCopy(responseText: String)
}
```

---

## Full Project Structure (~21 files)

```
smart-keyboard/                              (= e:\2026\self_projects\ai-keyboard\)
├── build.gradle.kts                          ← root build file
├── settings.gradle.kts
├── gradle.properties
├── gradlew                                   ← generated by gradle wrapper
├── gradlew.bat                               ← generated by gradle wrapper
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar                ← generated by gradle wrapper
│       └── gradle-wrapper.properties
├── app/
│   ├── build.gradle.kts                      ← app module build file
│   ├── proguard-rules.pro
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml
│           ├── kotlin/
│           │   └── com/ilinxa/smartkeyboard/
│           │       ├── PrefsManager.kt
│           │       ├── WebhookClient.kt
│           │       ├── ResponsePopup.kt       [NEW]
│           │       ├── OverlayManager.kt
│           │       ├── SmartAccessibilityService.kt
│           │       └── MainActivity.kt
│           └── res/
│               ├── layout/
│               │   └── activity_main.xml
│               ├── drawable/
│               │   ├── ic_magic.xml
│               │   ├── bg_floating_button.xml
│               │   └── bg_popup.xml
│               ├── values/
│               │   ├── colors.xml
│               │   ├── strings.xml
│               │   └── themes.xml
│               └── xml/
│                   └── accessibility_service_config.xml
```

---

## Implementation Order

### Phase 1: Project Scaffold

**Goal:** Gradle project resolves dependencies. `./gradlew tasks` succeeds.

**Step 1a: Bootstrap Gradle wrapper**
Cannot create `gradle-wrapper.jar` manually — it's a binary. Two approaches:
- **Option A (recommended):** Run `gradle wrapper --gradle-version 8.11.1` if Gradle is installed system-wide
- **Option B:** Copy wrapper files from an existing Android Studio project or official Gradle distribution
- This generates: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`

**Step 1b: Create build configuration files (4 files)**

| # | File | Key Content |
|---|------|-------------|
| 1 | `gradle/wrapper/gradle-wrapper.properties` | `distributionUrl=https\://services.gradle.org/distributions/gradle-8.11.1-bin.zip` |
| 2 | `settings.gradle.kts` | pluginManagement repos (google, mavenCentral, gradlePluginPortal), dependencyResolution (FAIL_ON_PROJECT_REPOS), `rootProject.name = "SmartKeyboard"`, `include(":app")` |
| 3 | `build.gradle.kts` (root) | `id("com.android.application") version "8.7.3" apply false`, `id("org.jetbrains.kotlin.android") version "2.0.21" apply false` |
| 4 | `gradle.properties` | `org.gradle.jvmargs=-Xmx2048m`, `android.useAndroidX=true`, `kotlin.code.style=official`, `android.nonTransitiveRClass=true` |

**Step 1c: Create app module build file**

| # | File | Key Content |
|---|------|-------------|
| 5 | `app/build.gradle.kts` | namespace `com.ilinxa.smartkeyboard`, compileSdk 35, minSdk 28, targetSdk 35, Java 17 target |

**Dependencies block (4 deps):**
```kotlin
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    // org.json is part of Android SDK — do NOT add as dependency
}
```

**Verify:** `./gradlew tasks` completes without errors.

---

### Phase 2: Resources & Manifest

**Goal:** All XML resources compile. App installs but has no Kotlin source yet.

#### File 6: `app/proguard-rules.pro`
```proguard
# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
```

#### File 7: `app/src/main/AndroidManifest.xml`
Per original spec exactly:
- `<uses-permission android:name="android.permission.INTERNET" />`
- `<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />` (fallback)
- `<activity android:name=".MainActivity">` with MAIN/LAUNCHER intent filter
- `<service android:name=".SmartAccessibilityService">` with:
  - `android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"`
  - Intent filter for `android.accessibilityservice.AccessibilityService`
  - `meta-data` pointing to `@xml/accessibility_service_config`

#### File 8: `app/src/main/res/values/colors.xml`
Per original spec:
```
bg_primary    = #0F0F23
bg_surface    = #1A1A2E
bg_card       = #16213E
accent_primary    = #6C5CE7  (purple — main accent)
accent_secondary  = #00D2D3  (teal — Copy button)
accent_success    = #00B894  (green — Accept button)
accent_error      = #FF6B6B  (red — error states)
text_primary      = #FFFFFF
text_secondary    = #B0B0CC
text_dimmed       = #606080
```

#### File 9: `app/src/main/res/values/strings.xml`
- `app_name` = "Smart Keyboard"
- `accessibility_service_description` = full description per original spec (explains what data is accessed and where it's sent)
- UI labels for activity_main.xml: section titles, button text, hints, placeholder text
- Android 13+ setup instructions text

#### File 10: `app/src/main/res/values/themes.xml`
```xml
<style name="AppTheme" parent="Theme.MaterialComponents.DayNight.NoActionBar">
    colorPrimary = @color/accent_primary
    colorPrimaryVariant = @color/accent_primary
    colorSecondary = @color/accent_secondary
    android:windowBackground = @color/bg_primary
    android:statusBarColor = @color/bg_primary
    android:navigationBarColor = @color/bg_primary
</style>
```

#### File 11: `app/src/main/res/xml/accessibility_service_config.xml`
Per original spec with all verified flags:
- `accessibilityEventTypes="typeViewFocused|typeViewTextChanged|typeWindowStateChanged"`
- `accessibilityFeedbackType="feedbackGeneric"`
- `notificationTimeout="100"`
- `canRetrieveWindowContent="true"` — **REQUIRED** for findFocus() and getSource()
- `canPerformGestures="false"` — minimal permissions
- `accessibilityFlags="flagDefault|flagRetrieveInteractiveWindows|flagReportViewIds"`
  - `flagRetrieveInteractiveWindows` — needed for cross-window focus (overlay on top)
  - `flagReportViewIds` — useful for debugging
- `description="@string/accessibility_service_description"`

#### File 12: Drawable XMLs (3 files)

**`ic_magic.xml`** — sparkle/wand vector icon:
- 24dp × 24dp viewport
- White fill (#FFFFFF)
- Star/sparkle path data

**`bg_floating_button.xml`** — floating button background:
- `<shape android:shape="oval">`
- Solid fill: `@color/accent_primary` (#6C5CE7)
- Size: 56dp × 56dp

**`bg_popup.xml`** — popup card background:
- `<shape android:shape="rectangle">`
- Corners: 16dp radius
- Solid fill: `@color/bg_card` (#16213E)

#### File 13: `app/src/main/res/layout/activity_main.xml`

**Structure:** `ScrollView` > `LinearLayout` (vertical, padding 16dp)

**Content from top to bottom:**
1. **Header area:**
   - App title "Smart Keyboard" (24sp, bold, text_primary)
   - Subtitle description (14sp, text_secondary)
   - 16dp spacer

2. **"Webhook Settings" CardView** (bg_card, 16dp corner radius, 16dp padding):
   - Section header: "Webhook Settings" (accent_primary, bold, 16sp)
   - `EditText` — Webhook URL (id: `etWebhookUrl`, inputType: textUri, hint: "https://your-webhook.com/endpoint")
   - `EditText` — Request Field Name (id: `etInputField`, hint: "JSON key name (default: text)")
   - `EditText` — Response Field Path (id: `etOutputField`, hint: "Dot notation (e.g. choices.0.message.content)")
   - `EditText` — Custom Headers (id: `etHeaders`, multiline, hint: "One per line: Key: Value")
   - `EditText` — Timeout (id: `etTimeout`, inputType: number, hint: "Seconds (default: 30)")
   - 12dp spacer
   - `Button` — "Save Settings" (id: `btnSave`, accent_primary background)
   - `Button` — "Test Connection" (id: `btnTest`, accent_secondary background)
   - All EditTexts: bg_surface background, 12dp corner radius, white text, text_dimmed hints, 12dp padding

3. **"Service Status" CardView** (bg_card, 16dp corner radius, 16dp padding):
   - Section header: "Accessibility Service" (accent_primary, bold, 16sp)
   - `TextView` — Status (id: `tvServiceStatus`, shows "Enabled ✓" green or "Disabled ✗" red)
   - `Button` — "Enable Accessibility Service" (id: `btnEnableService`)

4. **"Android 13+ Setup" CardView** (bg_card, 16dp corner radius, 16dp padding):
   - Title: "Setup for Android 13+" (accent_primary, bold)
   - Step-by-step instructions:
     1. Try to enable the Accessibility Service (gets blocked — this triggers the flag)
     2. Go to Settings → Apps → Smart Keyboard
     3. Tap three-dot menu (⋮) → "Allow restricted settings"
     4. Authenticate with PIN/fingerprint
     5. Return to Accessibility Settings and enable
   - Note: "If installed via ADB, this step is not needed"
   - **Samsung note:** "Samsung One UI 6+ users: disable Auto Blocker first (Settings → Security → Auto Blocker → Off)"

**Verify:** `./gradlew assembleDebug` — resource compilation should succeed (will fail on missing Kotlin source).

---

### Phase 3: Kotlin Source (6 files, strict dependency order)

---

#### File 14: `PrefsManager.kt`
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/PrefsManager.kt`

**Defines:** `WebhookConfig` data class (at top of file)

**Constructor:** `PrefsManager(context: Context)`
- Uses `context.getSharedPreferences("smart_keyboard_prefs", Context.MODE_PRIVATE)`

**Properties (individual getters/setters for MainActivity):**
| Property | Type | Default | SharedPrefs Key |
|----------|------|---------|-----------------|
| `webhookUrl` | String | `""` | `"webhook_url"` |
| `inputFieldName` | String | `"text"` | `"input_field_name"` |
| `outputFieldPath` | String | `"result"` | `"output_field_path"` |
| `customHeaders` | String | `"Content-Type: application/json"` | `"custom_headers"` |
| `timeoutSeconds` | Int | `30` | `"timeout_seconds"` |
| `buttonPositionY` | Int | `-1` (sentinel = center) | `"button_position_y"` |

**Bundle method:**
```kotlin
fun getWebhookConfig(): WebhookConfig {
    // Reads all values atomically
    // Parses customHeaders string → Map<String, String>
    //   Split by newlines, split each line on first ":", trim both parts
    //   Skip blank lines and lines without ":"
}
```

---

#### File 15: `WebhookClient.kt`
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/WebhookClient.kt`

**Defines:** `TextProcessor` interface, `ProcessResult` sealed class (at top of file)

**Class:** `WebhookClient(private val prefsManager: PrefsManager) : TextProcessor`

**Key implementation details:**
- **OkHttpClient caching:** stored as instance var, recreated only when `timeoutSeconds` changes
  ```kotlin
  private var client: OkHttpClient? = null
  private var lastTimeout: Int = -1
  private fun getOrCreateClient(timeout: Int): OkHttpClient
  ```
- **processText():** `suspend fun` using `withContext(Dispatchers.IO)`:
  1. Read `WebhookConfig` from PrefsManager
  2. Validate URL (not blank, starts with http:// or https://)
  3. Build JSON body: `JSONObject().put(config.inputFieldName, text)`
  4. Build OkHttp Request with URL, POST body, headers from config
  5. Execute synchronously inside IO dispatcher
  6. Parse response body using `navigateJsonPath()`
  7. Return `ProcessResult.Success` or `ProcessResult.Error`

- **navigateJsonPath(json, path):** `private fun`
  - Split path by `.`
  - For each segment: numeric → `JSONArray.get(index)`, string → `JSONObject.get(key)`
  - If any step fails (JSONException), return `null`
  - Caller falls back to raw response body when null

- **Error handling:** catch-all in processText:
  - `SocketTimeoutException` → `"Request timed out after ${config.timeoutSeconds}s"`
  - `MalformedURLException` → `"Invalid webhook URL"`
  - `IOException` → `"Network error: ${e.message}"`
  - `JSONException` → `"Invalid JSON response"`
  - `Exception` → `"Unexpected error: ${e.message}"`

- **Important:** Uses `org.json.JSONObject`/`JSONArray` from Android SDK — NO gradle dependency

---

#### File 16: `ResponsePopup.kt` *(NEW — split from original OverlayManager)*
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/ResponsePopup.kt`

**Defines:** `ResponsePopup.Callbacks` nested interface

**Constructor:** `ResponsePopup(private val context: Context, private val windowManager: WindowManager, private val callbacks: Callbacks)`

**Public API:**
- `fun show(originalText: String, responseText: String)`
- `fun dismiss()`
- `fun isShowing(): Boolean`

**show() builds two overlay views programmatically:**

**View 1 — Dim background:**
- Full-screen `View` with `#80000000` background color
- `TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_FOCUSABLE`
- OnClickListener → `callbacks.onReject()` then `dismiss()` (tap-outside = dismiss)

**View 2 — Popup card (on top of dim):**
- `LinearLayout` (vertical), background `bg_popup`, padding 20dp
- `TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_FOCUSABLE`
- Width: 85% of `DisplayMetrics.widthPixels`
- `gravity = Gravity.CENTER`
- Children:
  1. Title `TextView`: "✨ Smart Keyboard" (white, bold, 18sp)
  2. "Original:" label (text_dimmed, 14sp)
  3. `ScrollView` (maxHeight 150dp) → `TextView` with original text (bg_surface background, text_secondary color, 12dp padding, 12dp corner radius)
  4. "Suggestion:" label (accent_primary, 14sp)
  5. `ScrollView` (maxHeight 150dp) → `TextView` with response text (accent_primary bg with 20% alpha, text_primary color, 12dp padding, 12dp corner radius)
  6. `LinearLayout` (horizontal, weight-based) with 3 buttons:
     - "✗ Reject" → gray `#636e72`, calls `callbacks.onReject()` + `dismiss()`
     - "📋 Copy" → teal `#00D2D3`, calls `callbacks.onCopy(responseText)` + `dismiss()`
     - "✓ Accept" → green `#00B894`, calls `callbacks.onAccept(responseText)` + `dismiss()`

**dismiss():**
- Wrap each `windowManager.removeView()` in try/catch for `IllegalArgumentException`
- Remove popup first, then dim
- Set `showing = false`

---

#### File 17: `OverlayManager.kt`
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/OverlayManager.kt`

**Defines:** `OverlayActionListener` interface

**Constructor:** `OverlayManager(private val context: Context, private val prefsManager: PrefsManager, private val listener: OverlayActionListener)`

**Public API:**
- `fun showButton()`
- `fun removeOverlay()`
- `fun setLoadingState()`
- `fun setIdleState()`
- `fun setErrorState()` — flash red, auto-reset to idle after 1s
- `fun showResponse(originalText: String, responseText: String)`

**Floating button:**
- `FrameLayout` containing `ImageView` (ic_magic) + hidden `ProgressBar` (circular, indeterminate, small)
- **WindowManager.LayoutParams:**
  - `type = TYPE_ACCESSIBILITY_OVERLAY`
  - `flags = FLAG_NOT_FOCUSABLE` — **critical: prevents stealing focus from text input**
  - `format = PixelFormat.TRANSLUCENT`
  - `width = 56dp`, `height = 56dp`
  - `gravity = Gravity.END or Gravity.TOP`
  - Initial Y: `prefsManager.buttonPositionY` (or screen center if -1)

**Drag via OnTouchListener:**
- `ACTION_DOWN`: save initial touch position + layoutParams.y
- `ACTION_MOVE`: update `layoutParams.y` += delta, call `windowManager.updateViewLayout()`
- `ACTION_UP`: if total movement < 10dp → treat as **tap** → call `listener.onWebhookButtonTapped()`. Otherwise → **drag end** → save Y to `prefsManager.buttonPositionY`

**Debounce:**
- `var isProcessing = false`
- Tap handler checks: if `isProcessing` → ignore tap
- `setLoadingState()` sets `isProcessing = true`
- `setIdleState()` / `setErrorState()` sets `isProcessing = false`

**State transitions:**
- **Idle:** ImageView visible, ProgressBar hidden
- **Loading:** ImageView hidden, ProgressBar visible
- **Error:** button background tint → `#FF6B6B`, `postDelayed(1000ms)` → reset to idle

**showResponse():**
1. Hide floating button (set GONE or remove temporarily)
2. Create `ResponsePopup` with `Callbacks` that delegate:
   - `onAccept(text)` → `listener.onResponseAccepted(text)` → re-show button → setIdleState()
   - `onReject()` → `listener.onResponseRejected()` → re-show button → setIdleState()
   - `onCopy(text)` → `listener.onResponseCopied(text)` → re-show button → setIdleState()
3. Call `popup.show(originalText, responseText)`

**removeOverlay():**
- Dismiss any showing popup
- Remove floating button from WindowManager (try/catch for IllegalArgumentException)

---

#### File 18: `SmartAccessibilityService.kt`
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/SmartAccessibilityService.kt`

**Extends:** `AccessibilityService`, **implements:** `OverlayActionListener`

**NO companion object { var instance }** — service status is checked via system `AccessibilityManager` API (no static reference needed).

**Instance variables:**
```kotlin
private var overlayManager: OverlayManager? = null
private var textProcessor: TextProcessor? = null
private var prefsManager: PrefsManager? = null
private var currentFocusedNode: AccessibilityNodeInfo? = null
private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
```

**Lifecycle methods:**

`onServiceConnected()`:
- Init PrefsManager, WebhookClient (as TextProcessor), OverlayManager (passing `this` as listener)
- Call `overlayManager.showButton()`

`onAccessibilityEvent(event)`:
- On `TYPE_VIEW_FOCUSED`: check `event.source`, if `isEditable` → recycle old `currentFocusedNode`, store new one
- Non-editable sources → recycle immediately

`onInterrupt()`: empty (required override)

`onDestroy()`:
- `serviceScope.cancel()`
- `overlayManager?.removeOverlay()`
- `currentFocusedNode?.recycle()`
- `currentFocusedNode = null`

**Text reading — dual strategy (per official Android docs):**
```kotlin
private fun getCurrentText(): String? {
    // Primary: findFocus — most reliable, gets real-time state
    val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    if (node != null && node.isEditable) return node.text?.toString()
    // Fallback: event-tracked node
    return currentFocusedNode?.text?.toString()
}
```

**Text replacement:**
```kotlin
private fun replaceText(newText: String): Boolean {
    val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: currentFocusedNode ?: return false
    val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
    }
    return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
}
```
Note: `ACTION_SET_TEXT` also places cursor at end automatically.

**OverlayActionListener implementation:**

`onWebhookButtonTapped()`:
1. `getCurrentText()` → null? toast "Tap a text field first", return
2. Text blank? toast "Type something first", return
3. `overlayManager.setLoadingState()`
4. `serviceScope.launch {}`:
   - `textProcessor.processText(text)`
   - Success → `overlayManager.showResponse(original, response)`
   - Error → `showToast(message)`, `overlayManager.setErrorState()`

`onResponseAccepted(newText)`:
- `replaceText(newText)` → if returns false: toast "Couldn't replace text — use Copy instead"

`onResponseCopied(text)`:
- `ClipboardManager.setPrimaryClip(ClipData.newPlainText("Smart Keyboard", text))`
- Toast "Copied to clipboard"

`onResponseRejected()`:
- No-op (popup already dismissed by OverlayManager)

**Thread safety:** All accessibility events and UI callbacks run on main thread. Coroutine reads `currentFocusedNode` before launching IO work. No synchronization needed.

**Node recycling strategy:**
- `currentFocusedNode` recycled when replaced or in `onDestroy()`
- Nodes from `findFocus()` used immediately, not stored — managed by framework
- Event `source` nodes: stored if editable, recycled immediately if not

---

#### File 19: `MainActivity.kt`
**Path:** `app/src/main/kotlin/com/ilinxa/smartkeyboard/MainActivity.kt`

**Extends:** `AppCompatActivity`

**Instance variables:**
- `lateinit var prefsManager: PrefsManager`
- View references via `findViewById`: `etWebhookUrl`, `etInputField`, `etOutputField`, `etHeaders`, `etTimeout`, `tvServiceStatus`, `btnSave`, `btnTest`, `btnEnableService`

**`onCreate()`:**
- `setContentView(R.layout.activity_main)`
- Init `prefsManager = PrefsManager(this)`
- Find all views by ID
- `loadSettings()` — populate EditTexts from PrefsManager
- Set click listeners: Save → `saveSettings()`, Test → `testConnection()`, Enable → `openAccessibilitySettings()`

**`onResume()`:**
- `updateServiceStatus()` — re-check every time activity resumes

**`loadSettings()`:**
- Read each value from `prefsManager` individual getters → set on EditText

**`saveSettings()`:**
1. Read values from EditTexts
2. Validate URL: not blank + starts with `http://` or `https://` → show error Snackbar if invalid
3. Validate timeout: parse to Int, default to 30 if invalid or ≤ 0
4. Save all to `prefsManager` via individual setters
5. Show success Snackbar "Settings saved"

**`testConnection()`:**
1. Call `saveSettings()` first (so WebhookClient uses current values)
2. If save validation failed, return
3. `lifecycleScope.launch`:
   - Show Snackbar "Testing..."
   - `WebhookClient(prefsManager).processText("test")`
   - Success → green Snackbar "Connected! Response: ${result.text.take(100)}"
   - Error → red Snackbar "Error: ${result.message}"

**`updateServiceStatus()`:**
```kotlin
val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
val isEnabled = enabledServices.any {
    it.resolveInfo.serviceInfo.name == SmartAccessibilityService::class.java.name
}
tvServiceStatus.text = if (isEnabled) "Enabled ✓" else "Disabled ✗"
tvServiceStatus.setTextColor(ContextCompat.getColor(this,
    if (isEnabled) R.color.accent_success else R.color.accent_error))
```

**`openAccessibilitySettings()`:**
- `startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))`

---

## Edge Cases — Complete Mapping

| # | Edge Case | Handler Location | Implementation |
|---|-----------|-----------------|----------------|
| 1 | No focused input field | `Service.onWebhookButtonTapped()` | `getCurrentText()` returns null → toast "Tap a text field first" |
| 2 | Empty text field | `Service.onWebhookButtonTapped()` | `text.isBlank()` → toast "Type something first" |
| 3 | Webhook timeout | `WebhookClient.processText()` | catch `SocketTimeoutException` → `ProcessResult.Error` |
| 4 | Invalid webhook URL | `MainActivity.saveSettings()` + `WebhookClient` | Validate on save; also catch in client before request |
| 5 | Network error | `WebhookClient.processText()` | catch `IOException` → `ProcessResult.Error` |
| 6 | Response field not found | `WebhookClient.navigateJsonPath()` | Returns null → fall back to raw response body |
| 7 | Service killed by OS | Android framework | Overlay removed automatically; service destroyed; user re-enables from settings. `onDestroy()` cleans up. |
| 8 | Long response text | `ResponsePopup.show()` | ScrollViews with 150dp maxHeight on both text areas |
| 9 | Button visible during popup | `OverlayManager.showResponse()` | Hides button before showing popup; re-shows on dismiss |
| 10 | Multiple rapid taps | `OverlayManager` tap handler | `isProcessing` flag — ignore taps while true |
| 11 | App blocks ACTION_SET_TEXT | `Service.onResponseAccepted()` | `performAction` returns false → toast "use Copy instead" |
| 12 | Node memory leak | `Service.onAccessibilityEvent()` + `onDestroy()` | Recycle old node on new focus; recycle all in destroy |
| 13 | Overlay removed unexpectedly | `ResponsePopup.dismiss()` + `OverlayManager.removeOverlay()` | try/catch `IllegalArgumentException` |

---

## Android 13+ Sideloading Notes

**Restricted Settings workaround (still valid as of Android 15):**
1. First attempt to enable → gets blocked (triggers the restriction flag)
2. Settings → Apps → Smart Keyboard → ⋮ menu → "Allow restricted settings"
3. Authenticate → return to Accessibility Settings → enable works

**Step 1 is critical:** The menu option doesn't appear until the first failed attempt.

**ADB bypass:** `adb install app.apk` uses session-based installation → no restriction.

**Samsung Auto Blocker:** One UI 6+ blocks sideloading entirely. User must disable first: Settings → Security and privacy → Auto Blocker → Off.

All of this is documented in the activity_main.xml setup instructions card.

---

## Verification Plan

### Phase 1 checkpoint:
- `./gradlew tasks` completes without errors

### Phase 2 checkpoint:
- `./gradlew assembleDebug` — resource compilation succeeds (missing Kotlin source errors expected)

### Phase 3 — Full end-to-end:
1. `./gradlew assembleDebug` succeeds
2. `adb install app/build/outputs/apk/debug/app-debug.apk`
3. Open app → configure webhook URL (e.g., RequestBin or n8n endpoint)
4. Save Settings → green snackbar "Settings saved"
5. Test Connection → green snackbar with response preview
6. Enable Accessibility Service → follow Android 13+ steps if needed
7. Floating button appears on screen
8. Open another app (WhatsApp, Chrome, Notes) → tap text field → type text
9. Tap floating button → loading spinner shows
10. Response popup appears with original + suggestion text
11. Tap Accept → text in field replaced with webhook response
12. Repeat → tap Copy → verify clipboard contains response
13. Repeat → tap Reject → popup dismissed, text unchanged
14. Drag button to new position → tap → after popup cycle, button returns to saved position
15. Test errors: bad URL → error toast; unreachable server → timeout toast
