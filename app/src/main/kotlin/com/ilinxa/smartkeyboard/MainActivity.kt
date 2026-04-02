package com.ilinxa.smartkeyboard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import android.widget.Button
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var prefsManager: PrefsManager

    private lateinit var etWebhookUrl: EditText
    private lateinit var etInputField: EditText
    private lateinit var etOutputField: EditText
    private lateinit var etHeaders: EditText
    private lateinit var etTimeout: EditText
    private lateinit var tvServiceStatus: TextView
    private lateinit var btnSave: Button
    private lateinit var btnTest: Button
    private lateinit var btnEnableService: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefsManager = PrefsManager(this)

        etWebhookUrl = findViewById(R.id.etWebhookUrl)
        etInputField = findViewById(R.id.etInputField)
        etOutputField = findViewById(R.id.etOutputField)
        etHeaders = findViewById(R.id.etHeaders)
        etTimeout = findViewById(R.id.etTimeout)
        tvServiceStatus = findViewById(R.id.tvServiceStatus)
        btnSave = findViewById(R.id.btnSave)
        btnTest = findViewById(R.id.btnTest)
        btnEnableService = findViewById(R.id.btnEnableService)

        loadSettings()

        btnSave.setOnClickListener { saveSettings() }
        btnTest.setOnClickListener { testConnection() }
        btnEnableService.setOnClickListener { openAccessibilitySettings() }
    }

    override fun onResume() {
        super.onResume()
        updateServiceStatus()
    }

    private fun loadSettings() {
        etWebhookUrl.setText(prefsManager.webhookUrl)
        etInputField.setText(prefsManager.inputFieldName)
        etOutputField.setText(prefsManager.outputFieldPath)
        etHeaders.setText(prefsManager.customHeaders)
        etTimeout.setText(prefsManager.timeoutSeconds.toString())
    }

    private fun saveSettings(): Boolean {
        val url = etWebhookUrl.text.toString().trim()

        if (url.isBlank() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            showSnackbar(getString(R.string.toast_invalid_url), isError = true)
            return false
        }

        val timeout = etTimeout.text.toString().toIntOrNull()?.let {
            if (it > 0) it else 30
        } ?: 30

        prefsManager.webhookUrl = url
        prefsManager.inputFieldName = etInputField.text.toString().trim().ifBlank { "text" }
        prefsManager.outputFieldPath = etOutputField.text.toString().trim().ifBlank { "result" }
        prefsManager.customHeaders = etHeaders.text.toString()
        prefsManager.timeoutSeconds = timeout

        showSnackbar(getString(R.string.toast_settings_saved))
        return true
    }

    private fun testConnection() {
        if (!saveSettings()) return

        showSnackbar(getString(R.string.toast_testing))

        lifecycleScope.launch {
            val client = WebhookClient(prefsManager)
            when (val result = client.processText("test")) {
                is ProcessResult.Success -> {
                    showSnackbar("Connected! Response: ${result.text.take(100)}")
                }
                is ProcessResult.Error -> {
                    showSnackbar("Error: ${result.message}", isError = true)
                }
            }
        }
    }

    private fun updateServiceStatus() {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = am.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_GENERIC
        )
        val isEnabled = enabledServices.any {
            it.resolveInfo.serviceInfo.name == SmartAccessibilityService::class.java.name
        }

        if (isEnabled) {
            tvServiceStatus.text = getString(R.string.status_enabled)
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_success))
            tvServiceStatus.setBackgroundResource(R.drawable.bg_status_enabled)
        } else {
            tvServiceStatus.text = getString(R.string.status_disabled)
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_error))
            tvServiceStatus.setBackgroundResource(R.drawable.bg_status_disabled)
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun showSnackbar(message: String, isError: Boolean = false) {
        val snackbar = Snackbar.make(
            findViewById(android.R.id.content),
            message,
            Snackbar.LENGTH_LONG
        )
        if (isError) {
            snackbar.setBackgroundTint(
                ContextCompat.getColor(this, R.color.accent_error)
            )
        }
        snackbar.show()
    }
}
