package com.ilinxa.smartkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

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

    private var dimView: View? = null
    private var popupView: View? = null
    private var showing = false

    fun isShowing(): Boolean = showing

    fun show(originalText: String, responseText: String) {
        if (showing) return

        val displayMetrics = context.resources.displayMetrics
        val popupWidth = (displayMetrics.widthPixels * 0.85).toInt()

        // Dim background
        dimView = View(context).apply {
            setBackgroundColor(Color.parseColor("#CC000000"))
            setOnClickListener {
                callbacks.onReject()
                dismiss()
            }
        }
        val dimParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(dimView, dimParams)

        // Popup card
        popupView = buildPopupLayout(originalText, responseText, popupWidth, displayMetrics)
        val popupParams = WindowManager.LayoutParams(
            popupWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        windowManager.addView(popupView, popupParams)

        showing = true
    }

    fun dismiss() {
        try { popupView?.let { windowManager.removeView(it) } } catch (_: IllegalArgumentException) {}
        try { dimView?.let { windowManager.removeView(it) } } catch (_: IllegalArgumentException) {}
        popupView = null
        dimView = null
        showing = false
    }

    private fun buildPopupLayout(
        originalText: String,
        responseText: String,
        popupWidth: Int,
        displayMetrics: DisplayMetrics
    ): LinearLayout {
        val dp = { value: Int -> dpToPx(value, displayMetrics) }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = context.getDrawable(R.drawable.bg_popup)
            setPadding(dp(20), dp(20), dp(20), dp(20))

            // Title
            addView(TextView(context).apply {
                text = "\u2728 booboo"
                setTextColor(Color.WHITE)
                textSize = 18f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, dp(12))
            })

            // "Original:" label
            addView(TextView(context).apply {
                text = "Original:"
                setTextColor(Color.parseColor("#5A5A5A"))
                textSize = 13f
                setPadding(0, 0, 0, dp(4))
            })

            // Original text in scrollable area
            addView(buildScrollableText(originalText, Color.parseColor("#9E9E9E"), Color.parseColor("#1A1A1A"), dp(150), displayMetrics))

            // "Suggestion:" label
            addView(TextView(context).apply {
                text = "Suggestion:"
                setTextColor(Color.parseColor("#AAFF00"))
                textSize = 13f
                setPadding(0, dp(8), 0, dp(4))
            })

            // Response text in scrollable area
            addView(buildScrollableText(responseText, Color.parseColor("#F0F0F0"), Color.parseColor("#1A2A00"), dp(150), displayMetrics))

            // Buttons row
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(16), 0, 0)

                // Reject
                addView(buildButton("\u2717 Reject", Color.parseColor("#2E2E2E")) {
                    callbacks.onReject()
                    dismiss()
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                })

                // Copy
                addView(buildButton("\uD83D\uDCCB Copy", Color.parseColor("#2A2A2A")) {
                    callbacks.onCopy(responseText)
                    dismiss()
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                })

                // Accept
                addView(buildButton("\u2713 Accept", Color.parseColor("#AAFF00"), Color.parseColor("#121212")) {
                    callbacks.onAccept(responseText)
                    dismiss()
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                })
            })
        }
    }

    private fun buildScrollableText(
        text: String,
        textColor: Int,
        bgColor: Int,
        maxHeightPx: Int,
        displayMetrics: DisplayMetrics
    ): ScrollView {
        val dp = { value: Int -> dpToPx(value, displayMetrics) }
        return ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }

            addView(TextView(context).apply {
                this.text = text
                setTextColor(textColor)
                textSize = 14f
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = dp(12).toFloat()
                }
            })

            // Limit max height
            post {
                if (measuredHeight > maxHeightPx) {
                    layoutParams = layoutParams.apply {
                        height = maxHeightPx
                    }
                    requestLayout()
                }
            }
        }
    }

    private fun buildButton(text: String, bgColor: Int, textColor: Int = Color.WHITE, onClick: () -> Unit): Button {
        return Button(context).apply {
            this.text = text
            setTextColor(textColor)
            textSize = 13f
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpToPx(12, context.resources.displayMetrics).toFloat()
            }
            setPadding(
                dpToPx(8, context.resources.displayMetrics),
                dpToPx(10, context.resources.displayMetrics),
                dpToPx(8, context.resources.displayMetrics),
                dpToPx(10, context.resources.displayMetrics)
            )
            setOnClickListener { onClick() }
        }
    }

    private fun dpToPx(dp: Int, displayMetrics: DisplayMetrics): Int {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), displayMetrics).toInt()
    }
}
