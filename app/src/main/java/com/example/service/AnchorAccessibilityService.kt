package com.example.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.BlockingOverlayActivity
import com.example.R
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.repository.InstalledAppsRepository
import com.example.domain.model.ShieldPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AnchorAccessibilityService : AccessibilityService() {

    @Inject lateinit var preferencesRepository: AnchorPreferencesRepository
    @Inject lateinit var focusSessionManager: FocusSessionManager
    @Inject lateinit var installedAppsRepository: InstalledAppsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var latestPrefs: ShieldPreferences = ShieldPreferences()

    private var lastContentBlockMillis: Long = 0L
    private var pendingDismissMiniPlayerUntilMillis: Long = 0L
    private var defaultLauncherPackage: String? = null
    private var activeBannerView: LinearLayout? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        defaultLauncherPackage = resolveDefaultLauncherPackage()
        ensureAlertNotificationChannel()
        serviceScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                latestPrefs = prefs
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return

        // 1. Strict Study App Whitelist Guard (during active Focus/Stopwatch session)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (shouldBlockForegroundPackage(packageName)) {
                launchBlockingOverlay(packageName)
                return
            }
        }

        val now = System.currentTimeMillis()

        // 2. If we recently blocked a YouTube video/Short, close any spawned mini-player or PiP pop-up
        if (now < pendingDismissMiniPlayerUntilMillis) {
            closeYouTubeMiniPlayerOrPip()
        }

        // 3. Title & Description Keyword Blocker (YouTube Shorts, YouTube Videos, Instagram Reels, Facebook Reels)
        if (packageName in ShortFormDetector.TARGET_PACKAGES) {
            if (now - lastContentBlockMillis < CONTENT_BLOCK_COOLDOWN_MS) return

            val rootNode = rootInActiveWindow ?: return
            val decision = ShortFormDetector.evaluateActiveWindow(
                packageName = packageName,
                rootNode = rootNode,
                prefs = latestPrefs
            )

            if (decision.shouldBlock) {
                lastContentBlockMillis = now
                val isYouTube = packageName == ShortFormDetector.PKG_YOUTUBE ||
                    packageName == ShortFormDetector.PKG_YOUTUBE_REVANCED

                val reason = decision.matchedReason ?: "Blocked keyword matched"
                focusSessionManager.emitBlockedFeedAlert(decision.platformName, reason)
                showGoalReminderBanner(decision.platformName, reason)

                if (isYouTube) {
                    // Pause BEFORE pressing Back so YouTube does not trigger PiP pop-up mode,
                    // then dismiss any collapsed mini-player bar.
                    pendingDismissMiniPlayerUntilMillis = now + 3_500L
                    serviceScope.launch {
                        pauseActiveMediaPlayback(rootInActiveWindow)
                        delay(110L)
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        delay(220L)
                        closeYouTubeMiniPlayerOrPip()
                        delay(350L)
                        closeYouTubeMiniPlayerOrPip()
                    }
                } else {
                    pauseActiveMediaPlayback(rootNode)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
    }

    override fun onInterrupt() {
        removeBannerOverlay()
    }

    override fun onDestroy() {
        removeBannerOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun pauseActiveMediaPlayback(rootNode: AccessibilityNodeInfo?) {
        // 1. Click visible Pause control if present in the player
        ShortFormDetector.findPauseButtonNode(rootNode)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        // 2. Dispatch system media PAUSE key event so audio/video stops immediately (prevents PiP)
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun closeYouTubeMiniPlayerOrPip() {
        // Check active window for YouTube's collapsed mini-player bar and click Close ("X")
        val root = rootInActiveWindow
        val miniClose = ShortFormDetector.findYouTubeMiniPlayerCloseNode(root)
        if (miniClose != null) {
            pauseActiveMediaPlayback(root)
            miniClose.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            pendingDismissMiniPlayerUntilMillis = 0L
            return
        }

        // Check all interactive windows for a floating YouTube Picture-in-Picture pop-up window
        val screenHeight = resources.displayMetrics.heightPixels
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (window in allWindows) {
            val winRoot = window.root ?: continue
            val pkg = winRoot.packageName?.toString() ?: continue
            if (pkg != ShortFormDetector.PKG_YOUTUBE && pkg != ShortFormDetector.PKG_YOUTUBE_REVANCED) {
                continue
            }
            val bounds = Rect()
            window.getBoundsInScreen(bounds)
            val isFloatingPipSize = bounds.height() in 1..(screenHeight / 2) &&
                window.type != AccessibilityWindowInfo.TYPE_SYSTEM
            if (isFloatingPipSize) {
                pauseActiveMediaPlayback(winRoot)
                val pipClose = ShortFormDetector.findPipCloseNode(winRoot)
                    ?: ShortFormDetector.findYouTubeMiniPlayerCloseNode(winRoot)
                if (pipClose != null) {
                    pipClose.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    pendingDismissMiniPlayerUntilMillis = 0L
                }
            }
        }
    }

    private fun shouldBlockForegroundPackage(packageName: String): Boolean {
        val snapshot = focusSessionManager.timerSnapshot.value
        if (!snapshot.isBlockingEnforced) return false
        if (packageName == this.packageName) return false
        if (packageName == defaultLauncherPackage) return false
        if (packageName in SYSTEM_EXEMPT_PACKAGES || isSystemKeyboardOrPermissionPkg(packageName)) {
            return false
        }
        return !latestPrefs.whitelistedPackages.contains(packageName)
    }

    private fun launchBlockingOverlay(blockedPackage: String) {
        if (!focusSessionManager.canLaunchBlockOverlayNow()) return
        val appLabel = installedAppsRepository.getAppDisplayName(blockedPackage)
        val intent = Intent(this, BlockingOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_PACKAGE, blockedPackage)
            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_APP_NAME, appLabel)
        }
        startActivity(intent)
    }

    private fun showGoalReminderBanner(platformName: String, reason: String) {
        val message = "$platformName • $reason"

        if (Settings.canDrawOverlays(this)) {
            showMonochromeOverlayPill(message)
        } else {
            postFallbackAlertNotification(platformName, message)
        }
    }

    private fun showMonochromeOverlayPill(message: String) {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        removeBannerOverlay()

        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (14 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2000000"))
                cornerRadius = 18f * density
                setStroke((1.2f * density).toInt(), Color.parseColor("#FFFFFF"))
            }
            elevation = 12f * density
        }

        val titleView = TextView(this).apply {
            text = getString(R.string.overlay_blocked_title).uppercase()
            setTextColor(Color.parseColor("#FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = 0.12f
            paint.isFakeBoldText = true
        }
        val bodyView = TextView(this).apply {
            text = message
            setTextColor(Color.parseColor("#D4D4D8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        }

        container.addView(titleView)
        container.addView(bodyView)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (56 * density).toInt()
        }

        runCatching {
            wm.addView(container, params)
            activeBannerView = container
            serviceScope.launch {
                delay(2_600L)
                removeBannerOverlay()
            }
        }
    }

    private fun removeBannerOverlay() {
        val view = activeBannerView ?: return
        activeBannerView = null
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeViewImmediate(view) }
    }

    private fun postFallbackAlertNotification(platformName: String, message: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("$platformName Blocked")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify(ALERT_NOTIFICATION_ID, notification)
    }

    private fun ensureAlertNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun resolveDefaultLauncherPackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(
                homeIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.activityInfo?.packageName
    }

    private fun isSystemKeyboardOrPermissionPkg(packageName: String): Boolean {
        return packageName.contains("inputmethod", ignoreCase = true) ||
            packageName.contains("keyboard", ignoreCase = true) ||
            packageName.contains("gboard", ignoreCase = true) ||
            packageName.contains("permissioncontroller", ignoreCase = true) ||
            packageName.contains("packageinstaller", ignoreCase = true)
    }

    companion object {
        private const val CONTENT_BLOCK_COOLDOWN_MS = 1_200L
        private const val ALERT_CHANNEL_ID = "anchor_alerts_channel"
        private const val ALERT_NOTIFICATION_ID = 4022

        val SYSTEM_EXEMPT_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.phone",
            "com.google.android.gms"
        )
    }
}
