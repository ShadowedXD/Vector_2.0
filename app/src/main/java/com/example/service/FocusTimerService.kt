package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.BlockingOverlayActivity
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.repository.InstalledAppsRepository
import com.example.domain.model.PomodoroPhase
import com.example.domain.model.ShieldPreferences
import com.example.domain.model.TimerMode
import com.example.domain.model.TimerRunState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class FocusTimerService : Service() {

    @Inject lateinit var focusSessionManager: FocusSessionManager
    @Inject lateinit var preferencesRepository: AnchorPreferencesRepository
    @Inject lateinit var installedAppsRepository: InstalledAppsRepository
    @Inject lateinit var permissionChecker: PermissionChecker

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null
    private var usageMonitorJob: Job? = null

    @Volatile
    private var latestPrefs: ShieldPreferences = ShieldPreferences()
    private var defaultLauncherPackage: String? = null

    override fun onCreate() {
        super.onCreate()
        defaultLauncherPackage = resolveDefaultLauncherPackage()
        createChannels()
        serviceScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                latestPrefs = prefs
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTimer()
            ACTION_PAUSE -> pauseTimer()
            ACTION_RESUME -> resumeTimer()
            ACTION_STOP_AND_SAVE -> stopAndSaveTimer()
            ACTION_SKIP_BREAK -> skipBreak()
            ACTION_RESET -> resetTimer()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tickerJob?.cancel()
        usageMonitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTimer() {
        focusSessionManager.updateTimerState { current ->
            current.copy(
                runState = TimerRunState.RUNNING,
                sessionStartedAtMillis = if (current.sessionStartedAtMillis == 0L) {
                    System.currentTimeMillis()
                } else {
                    current.sessionStartedAtMillis
                }
            )
        }
        promoteToForeground()
        startTickerLoop()
        startUsageStatsFallbackMonitor()
    }

    private fun pauseTimer() {
        tickerJob?.cancel()
        usageMonitorJob?.cancel()
        focusSessionManager.updateTimerState { it.copy(runState = TimerRunState.PAUSED) }
        updateNotification()
    }

    private fun resumeTimer() {
        focusSessionManager.updateTimerState { it.copy(runState = TimerRunState.RUNNING) }
        promoteToForeground()
        startTickerLoop()
        startUsageStatsFallbackMonitor()
    }

    private fun skipBreak() {
        tickerJob?.cancel()
        usageMonitorJob?.cancel()
        serviceScope.launch {
            focusSessionManager.onPomodoroPhaseCompleted()
            stopForegroundCompat()
        }
    }

    private fun resetTimer() {
        tickerJob?.cancel()
        usageMonitorJob?.cancel()
        serviceScope.launch {
            focusSessionManager.finishAndSaveCurrentSession(completed = false)
            stopForegroundCompat()
        }
    }

    private fun stopAndSaveTimer() {
        tickerJob?.cancel()
        usageMonitorJob?.cancel()
        serviceScope.launch {
            focusSessionManager.finishAndSaveCurrentSession(completed = true)
            stopForegroundCompat()
        }
    }

    private fun startTickerLoop() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var lastTick = SystemClock.elapsedRealtime()
            while (isActive && focusSessionManager.timerSnapshot.value.runState == TimerRunState.RUNNING) {
                delay(1_000L)
                val now = SystemClock.elapsedRealtime()
                val deltaSec = ((now - lastTick) / 1_000L).coerceAtLeast(1L)
                lastTick = now

                val snapshot = focusSessionManager.timerSnapshot.value
                if (snapshot.runState != TimerRunState.RUNNING) break

                when (snapshot.mode) {
                    TimerMode.STOPWATCH -> {
                        focusSessionManager.updateTimerState {
                            it.copy(elapsedSeconds = it.elapsedSeconds + deltaSec)
                        }
                        updateNotification()
                    }

                    TimerMode.POMODORO -> {
                        val nextRemaining = (snapshot.remainingSeconds - deltaSec).coerceAtLeast(0L)
                        if (nextRemaining == 0L) {
                            val nextPhase = focusSessionManager.onPomodoroPhaseCompleted()
                            notifyPhaseCompleted(snapshot.phase, nextPhase)
                            usageMonitorJob?.cancel()
                            stopForeground(STOP_FOREGROUND_DETACH)
                            stopSelf()
                            break
                        } else {
                            focusSessionManager.updateTimerState {
                                it.copy(
                                    remainingSeconds = nextRemaining,
                                    elapsedSeconds = it.elapsedSeconds + deltaSec
                                )
                            }
                            updateNotification()
                        }
                    }
                }
            }
        }
    }

    /**
     * Secondary foreground-app monitor using UsageStatsManager so strict whitelisting
     * works reliably even when an app transition skips an Accessibility window event.
     */
    private fun startUsageStatsFallbackMonitor() {
        usageMonitorJob?.cancel()
        usageMonitorJob = serviceScope.launch {
            while (isActive) {
                delay(1_500L)
                val snapshot = focusSessionManager.timerSnapshot.value
                if (!snapshot.isBlockingEnforced) continue
                if (!permissionChecker.isUsageStatsGranted()) continue

                val foregroundPkg = queryForegroundPackageViaUsageStats() ?: continue
                if (shouldBlockPackage(foregroundPkg)) {
                    if (focusSessionManager.canLaunchBlockOverlayNow()) {
                        val label = installedAppsRepository.getAppDisplayName(foregroundPkg)
                        val intent = Intent(this@FocusTimerService, BlockingOverlayActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                            )
                            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_PACKAGE, foregroundPkg)
                            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_APP_NAME, label)
                        }
                        startActivity(intent)
                    }
                }
            }
        }
    }

    private fun queryForegroundPackageViaUsageStats(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val endTime = System.currentTimeMillis()
        val startTime = endTime - 10_000L
        val events = usm.queryEvents(startTime, endTime) ?: return null
        val event = UsageEvents.Event()
        var lastResumedPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                lastResumedPkg = event.packageName
            }
        }
        return lastResumedPkg
    }

    private fun shouldBlockPackage(pkg: String): Boolean {
        if (pkg == packageName) return false
        if (pkg == defaultLauncherPackage) return false
        if (pkg in AnchorAccessibilityService.SYSTEM_EXEMPT_PACKAGES) return false
        if (pkg.contains("inputmethod", ignoreCase = true) ||
            pkg.contains("keyboard", ignoreCase = true) ||
            pkg.contains("permissioncontroller", ignoreCase = true)
        ) {
            return false
        }
        return !latestPrefs.whitelistedPackages.contains(pkg)
    }

    private fun promoteToForeground() {
        val notification = buildTimerNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                TIMER_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(TIMER_NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(TIMER_NOTIFICATION_ID, buildTimerNotification())
    }

    private fun buildTimerNotification(): Notification {
        val snapshot = focusSessionManager.timerSnapshot.value
        val displaySeconds = if (snapshot.mode == TimerMode.POMODORO) {
            snapshot.remainingSeconds
        } else {
            snapshot.elapsedSeconds
        }
        val formattedTime = formatDuration(displaySeconds)
        val title = when (snapshot.mode) {
            TimerMode.STOPWATCH -> "Deep Work • $formattedTime"
            TimerMode.POMODORO -> "${snapshot.phase.displayName} • $formattedTime"
        }
        val subtitle = buildString {
            append(snapshot.subjectTag)
            if (snapshot.isBlockingEnforced) {
                append(" • Strict Shield On")
            } else if (snapshot.runState == TimerRunState.PAUSED) {
                append(" • Paused")
            }
        }

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FocusTimerService::class.java).apply {
                action = if (snapshot.runState == TimerRunState.RUNNING) ACTION_PAUSE else ACTION_RESUME
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleLabel = if (snapshot.runState == TimerRunState.RUNNING) {
            getString(R.string.action_pause)
        } else {
            getString(R.string.action_resume)
        }

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FocusTimerService::class.java).apply { action = ACTION_STOP_AND_SAVE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, TIMER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(snapshot.runState == TimerRunState.RUNNING)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(0, toggleLabel, toggleActionIntent)
            .addAction(0, getString(R.string.action_stop_save), stopIntent)

        if (snapshot.mode == TimerMode.POMODORO && snapshot.totalPhaseSeconds > 0L) {
            builder.setProgress(
                snapshot.totalPhaseSeconds.toInt(),
                (snapshot.totalPhaseSeconds - snapshot.remainingSeconds).toInt(),
                false
            )
        }
        return builder.build()
    }

    private fun notifyPhaseCompleted(finished: PomodoroPhase, next: PomodoroPhase) {
        triggerGentleChimeAndVibrate()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val contentIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, COMPLETION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("${finished.displayName} Complete")
            .setContentText("Ready for ${next.displayName}. Tap to continue.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        manager.notify(COMPLETION_NOTIFICATION_ID, notification)
    }

    private fun triggerGentleChimeAndVibrate() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(applicationContext, uri)?.play()
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(250L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(250L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(250L)
                }
            }
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val timerChannel = NotificationChannel(
                TIMER_CHANNEL_ID,
                getString(R.string.notif_channel_timer),
                NotificationManager.IMPORTANCE_LOW
            )
            val completionChannel = NotificationChannel(
                COMPLETION_CHANNEL_ID,
                getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(timerChannel)
            manager.createNotificationChannel(completionChannel)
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

    private fun formatDuration(totalSeconds: Long): String {
        val hours = totalSeconds / 3600L
        val mins = (totalSeconds % 3600L) / 60L
        val secs = totalSeconds % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    companion object {
        const val ACTION_START = "com.example.action.START_TIMER"
        const val ACTION_PAUSE = "com.example.action.PAUSE_TIMER"
        const val ACTION_RESUME = "com.example.action.RESUME_TIMER"
        const val ACTION_STOP_AND_SAVE = "com.example.action.STOP_SAVE_TIMER"
        const val ACTION_SKIP_BREAK = "com.example.action.SKIP_BREAK"
        const val ACTION_RESET = "com.example.action.RESET_TIMER"

        private const val TIMER_CHANNEL_ID = "anchor_timer_channel"
        private const val COMPLETION_CHANNEL_ID = "anchor_completion_channel"
        private const val TIMER_NOTIFICATION_ID = 4011
        private const val COMPLETION_NOTIFICATION_ID = 4012

        fun dispatchAction(context: Context, action: String) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                this.action = action
            }
            if (action == ACTION_START || action == ACTION_RESUME) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.startService(intent)
            }
        }
    }
}
