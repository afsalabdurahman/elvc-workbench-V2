package com.malayalamvoicefixer.app.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.malayalamvoicefixer.app.MainActivity
import com.malayalamvoicefixer.app.R
import com.malayalamvoicefixer.app.VoiceFixerApp
import com.malayalamvoicefixer.app.ui.popup.VoicePopupActivity
import kotlin.math.abs

/**
 * Grammarly-style draggable floating mic icon that stays docked to the edge of the screen
 * over WhatsApp. Tapping it immediately launches the compact Malayalam Voice Fixer popup
 * with recording started.
 */
class FloatingBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            (application as VoiceFixerApp).configStore.updateFloatingBubbleEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            (application as VoiceFixerApp).configStore.updateFloatingBubbleEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        if (bubbleView == null) {
            attachBubbleView()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        bubbleView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        bubbleView = null
    }

    private fun startForegroundNotification() {
        createNotificationChannel()
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingBubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_white)
            .setContentTitle("Malayalam Voice Fixer active")
            .setContentText("Tap the floating mic icon over WhatsApp to record Malayalam voice")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Turn Off", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Floating Voice Bubble",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps the Grammarly-style floating mic bubble ready over WhatsApp."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachBubbleView() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val sizePx = (56 * density).toInt()
        val iconPaddingPx = (14 * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels

        val container = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_bubble_circle)
            elevation = 10 * density
            contentDescription = "Record Malayalam voice"
            val micIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_mic_white)
                setPadding(iconPaddingPx, iconPaddingPx, iconPaddingPx, iconPaddingPx)
            }
            addView(
                micIcon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
            )
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - sizePx - (12 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.48f).toInt()
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false
        val touchSlopPx = (10 * density)

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx) {
                        moved = true
                    }
                    params.x = (initialX + dx).toInt()
                    params.y = (initialY + dy).toInt()
                    wm.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val popupIntent = VoicePopupActivity.createIntent(
                            this@FloatingBubbleService,
                            autoStartRecording = true,
                        )
                        startActivity(popupIntent)
                    } else {
                        // Snap smoothly to left or right edge
                        val margin = (10 * density).toInt()
                        params.x = if (params.x + sizePx / 2 < screenWidth / 2) {
                            margin
                        } else {
                            screenWidth - sizePx - margin
                        }
                        wm.updateViewLayout(container, params)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(container, params)
        bubbleView = container
    }

    companion object {
        private const val CHANNEL_ID = "malayalam_voice_bubble_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_STOP = "com.malayalamvoicefixer.app.action.STOP_BUBBLE"

        fun start(context: Context) {
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBubbleService::class.java))
        }
    }
}
