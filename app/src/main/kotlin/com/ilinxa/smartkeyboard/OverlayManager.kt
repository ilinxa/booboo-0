package com.ilinxa.smartkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar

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

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var buttonView: FrameLayout? = null
    private var iconView: ImageView? = null
    private var progressBar: ProgressBar? = null
    private var popup: ResponsePopup? = null
    private var isProcessing = false

    private val buttonSizePx: Int
        get() = dpToPx(56)

    fun showButton() {
        if (buttonView != null) return

        val container = FrameLayout(context)
        buttonView = container

        iconView = ImageView(context).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            visibility = View.GONE
        }

        container.background = context.getDrawable(R.drawable.bg_floating_button)
        container.clipToOutline = true
        container.addView(iconView)
        container.addView(progressBar)

        val displayMetrics = context.resources.displayMetrics
        val savedY = prefsManager.buttonPositionY
        val initialY = if (savedY == -1) displayMetrics.heightPixels / 2 - buttonSizePx / 2 else savedY

        val params = WindowManager.LayoutParams(
            buttonSizePx,
            buttonSizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            y = initialY
        }

        setupTouchListener(container, params)
        windowManager.addView(container, params)
    }

    fun removeOverlay() {
        popup?.dismiss()
        popup = null
        try { buttonView?.let { windowManager.removeView(it) } } catch (_: IllegalArgumentException) {}
        buttonView = null
        iconView = null
        progressBar = null
    }

    fun setLoadingState() {
        isProcessing = true
        iconView?.visibility = View.GONE
        progressBar?.visibility = View.VISIBLE
    }

    fun setIdleState() {
        isProcessing = false
        iconView?.visibility = View.VISIBLE
        progressBar?.visibility = View.GONE
        buttonView?.background = context.getDrawable(R.drawable.bg_floating_button)
    }

    fun setErrorState() {
        isProcessing = false
        iconView?.visibility = View.VISIBLE
        progressBar?.visibility = View.GONE
        buttonView?.background?.colorFilter =
            PorterDuffColorFilter(Color.parseColor("#FF5252"), PorterDuff.Mode.SRC_IN)
        handler.postDelayed({ setIdleState() }, 1000)
    }

    fun showResponse(originalText: String, responseText: String) {
        buttonView?.visibility = View.GONE

        popup = ResponsePopup(context, windowManager, object : ResponsePopup.Callbacks {
            override fun onAccept(responseText: String) {
                listener.onResponseAccepted(responseText)
                onPopupDismissed()
            }

            override fun onReject() {
                listener.onResponseRejected()
                onPopupDismissed()
            }

            override fun onCopy(responseText: String) {
                listener.onResponseCopied(responseText)
                onPopupDismissed()
            }
        })

        popup?.show(originalText, responseText)
    }

    private fun onPopupDismissed() {
        popup = null
        buttonView?.visibility = View.VISIBLE
        setIdleState()
    }

    private fun setupTouchListener(view: FrameLayout, params: WindowManager.LayoutParams) {
        var initialTouchY = 0f
        var initialParamY = 0
        var totalMoveDistance = 0f

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialTouchY = event.rawY
                    initialParamY = params.y
                    totalMoveDistance = 0f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = event.rawY - initialTouchY
                    totalMoveDistance += Math.abs(event.rawY - initialTouchY)
                    params.y = initialParamY + deltaY.toInt()
                    try { windowManager.updateViewLayout(view, params) } catch (_: IllegalArgumentException) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (totalMoveDistance < dpToPx(10)) {
                        if (!isProcessing) {
                            listener.onWebhookButtonTapped()
                        }
                    } else {
                        prefsManager.buttonPositionY = params.y
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
