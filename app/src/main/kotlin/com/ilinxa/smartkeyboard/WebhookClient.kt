package com.ilinxa.smartkeyboard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

interface TextProcessor {
    suspend fun processText(text: String): ProcessResult
}

sealed class ProcessResult {
    data class Success(val text: String) : ProcessResult()
    data class Error(val message: String) : ProcessResult()
}

class WebhookClient(private val prefsManager: PrefsManager) : TextProcessor {

    private var client: OkHttpClient? = null
    private var lastTimeout: Int = -1

    private fun getOrCreateClient(timeout: Int): OkHttpClient {
        if (client == null || lastTimeout != timeout) {
            client = OkHttpClient.Builder()
                .connectTimeout(timeout.toLong(), TimeUnit.SECONDS)
                .readTimeout(timeout.toLong(), TimeUnit.SECONDS)
                .writeTimeout(timeout.toLong(), TimeUnit.SECONDS)
                .build()
            lastTimeout = timeout
        }
        return client!!
    }

    override suspend fun processText(text: String): ProcessResult = withContext(Dispatchers.IO) {
        try {
            val config = prefsManager.getWebhookConfig()

            if (config.url.isBlank() ||
                !(config.url.startsWith("http://") || config.url.startsWith("https://"))
            ) {
                return@withContext ProcessResult.Error("Invalid webhook URL")
            }

            val jsonBody = JSONObject().put(config.inputFieldName, text).toString()
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonBody.toRequestBody(mediaType)

            val requestBuilder = Request.Builder()
                .url(config.url)
                .post(requestBody)

            config.headers.forEach { (key, value) ->
                requestBuilder.addHeader(key, value)
            }

            val httpClient = getOrCreateClient(config.timeoutSeconds)
            val response = httpClient.newCall(requestBuilder.build()).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                return@withContext ProcessResult.Error("HTTP ${response.code}: $responseBody")
            }

            val parsed = navigateJsonPath(responseBody, config.outputFieldPath)
            ProcessResult.Success(parsed ?: responseBody)

        } catch (e: SocketTimeoutException) {
            val timeout = prefsManager.getWebhookConfig().timeoutSeconds
            ProcessResult.Error("Request timed out after ${timeout}s")
        } catch (e: MalformedURLException) {
            ProcessResult.Error("Invalid webhook URL")
        } catch (e: IOException) {
            ProcessResult.Error("Network error: ${e.message}")
        } catch (e: JSONException) {
            ProcessResult.Error("Invalid JSON response")
        } catch (e: Exception) {
            ProcessResult.Error("Unexpected error: ${e.message}")
        }
    }

    private fun navigateJsonPath(json: String, path: String): String? {
        return try {
            val segments = path.split(".")
            var current: Any = JSONObject(json)

            for (segment in segments) {
                current = when {
                    segment.toIntOrNull() != null && current is JSONArray ->
                        current.get(segment.toInt())
                    current is JSONObject ->
                        current.get(segment)
                    else -> return null
                }
            }

            current.toString()
        } catch (e: JSONException) {
            null
        }
    }
}
