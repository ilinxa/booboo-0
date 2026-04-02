package com.ilinxa.smartkeyboard

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SmartAccessibilityService : AccessibilityService(), OverlayActionListener {

    private var overlayManager: OverlayManager? = null
    private var textProcessor: TextProcessor? = null
    private var prefsManager: PrefsManager? = null
    private var currentFocusedNode: AccessibilityNodeInfo? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefsManager = PrefsManager(this)
        textProcessor = WebhookClient(prefsManager!!)
        overlayManager = OverlayManager(this, prefsManager!!, this)
        overlayManager?.showButton()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val source = event.source ?: return
                if (source.isEditable) {
                    currentFocusedNode = source
                } else {
                    // Not editable, don't track
                }
            }
        }
    }

    override fun onInterrupt() {
        // Required override
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        overlayManager?.removeOverlay()
        currentFocusedNode = null
    }

    private fun getCurrentText(): String? {
        val node = try {
            rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        }
        if (node != null && node.isEditable) {
            return node.text?.toString()
        }
        return currentFocusedNode?.text?.toString()
    }

    private fun replaceText(newText: String): Boolean {
        val node = try {
            rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        } ?: currentFocusedNode ?: return false

        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                newText
            )
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    // OverlayActionListener implementation

    override fun onWebhookButtonTapped() {
        val text = getCurrentText()
        if (text == null) {
            showToast(getString(R.string.toast_tap_field))
            return
        }
        if (text.isBlank()) {
            showToast(getString(R.string.toast_type_something))
            return
        }

        overlayManager?.setLoadingState()

        serviceScope.launch {
            when (val result = textProcessor?.processText(text)) {
                is ProcessResult.Success -> {
                    overlayManager?.showResponse(text, result.text)
                }
                is ProcessResult.Error -> {
                    showToast(result.message)
                    overlayManager?.setErrorState()
                }
                null -> {
                    showToast("Text processor not initialized")
                    overlayManager?.setErrorState()
                }
            }
        }
    }

    override fun onResponseAccepted(newText: String) {
        val success = replaceText(newText)
        if (!success) {
            showToast(getString(R.string.toast_replace_failed))
        }
    }

    override fun onResponseRejected() {
        // No-op — popup already dismissed by OverlayManager
    }

    override fun onResponseCopied(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("booboo", text))
        showToast(getString(R.string.toast_copied))
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
