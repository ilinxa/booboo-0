package com.ilinxa.smartkeyboard

import android.content.Context
import android.content.SharedPreferences

data class WebhookConfig(
    val url: String,
    val inputFieldName: String,
    val outputFieldPath: String,
    val headers: Map<String, String>,
    val timeoutSeconds: Int
)

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("smart_keyboard_prefs", Context.MODE_PRIVATE)

    var webhookUrl: String
        get() = prefs.getString("webhook_url", "") ?: ""
        set(value) = prefs.edit().putString("webhook_url", value).apply()

    var inputFieldName: String
        get() = prefs.getString("input_field_name", "text") ?: "text"
        set(value) = prefs.edit().putString("input_field_name", value).apply()

    var outputFieldPath: String
        get() = prefs.getString("output_field_path", "result") ?: "result"
        set(value) = prefs.edit().putString("output_field_path", value).apply()

    var customHeaders: String
        get() = prefs.getString("custom_headers", "Content-Type: application/json")
            ?: "Content-Type: application/json"
        set(value) = prefs.edit().putString("custom_headers", value).apply()

    var timeoutSeconds: Int
        get() = prefs.getInt("timeout_seconds", 30)
        set(value) = prefs.edit().putInt("timeout_seconds", value).apply()

    var buttonPositionY: Int
        get() = prefs.getInt("button_position_y", -1)
        set(value) = prefs.edit().putInt("button_position_y", value).apply()

    fun getWebhookConfig(): WebhookConfig {
        val headersMap = customHeaders
            .split("\n")
            .filter { it.contains(":") }
            .associate { line ->
                val colonIndex = line.indexOf(":")
                line.substring(0, colonIndex).trim() to line.substring(colonIndex + 1).trim()
            }

        return WebhookConfig(
            url = webhookUrl,
            inputFieldName = inputFieldName,
            outputFieldPath = outputFieldPath,
            headers = headersMap,
            timeoutSeconds = timeoutSeconds
        )
    }
}
