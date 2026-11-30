package com.locktime.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.locktime.MainActivity
import com.locktime.R
import com.locktime.data.AppRule
import com.locktime.data.Store
import com.locktime.logic.BlockReason
import com.locktime.logic.Decision
import com.locktime.logic.RuleEngine
import com.locktime.ui.BlockActivity
import java.time.ZoneId

/**
 * Event-driven watcher: Android tells us whenever a window comes to the front.
 * No polling. The only timer is a single postDelayed for the running session / lock start.
 */
class LockService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store

    /** Tracked app currently in an allowed session, and when that stretch started. */
    private var currentPkg: String? = null
    private var enteredAt = 0L

    /** Last non-ignored package that came to the front (tracked or not). */
    private var lastFrontPkg: String? = null

    /**
     * App that is currently blocked. If it reaches the front again before the user goes
     * somewhere else (e.g. its splash screen opens its main screen on top of the block
     * screen), the block is shown again. Cleared when another app comes to the front or
     * after a PIN unlock.
     */
    private var blockedPkg: String? = null
    private var blockedReason = BlockReason.OPENINGS_USED

    private var ignored: Set<String> = emptySet()
    private var timer: Runnable? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> leaveCurrent(System.currentTimeMillis())
                // Screen woke straight into the app (no lock screen shown, e.g. within
                // Samsung's lock delay): resume tracking now, not at USER_PRESENT.
                Intent.ACTION_SCREEN_ON ->
                    if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) resumeFront()
                Intent.ACTION_USER_PRESENT -> resumeFront()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        store = Store.get(this)
        refreshIgnored()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenReceiver, f)
        goForeground()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) {
            // LockTime's own main screen counts as leaving the tracked app; the block
            // screen and dialogs don't (the blocked app is already handled then).
            if (event.className?.toString() == MainActivity::class.java.name) onFront(pkg)
            return
        }
        if (pkg in ignored) return
        // Real screens count. Windows of normal apps (ones with a launcher icon) also count
        // even when Android reports a generic class (e.g. a splash/starting window when an
        // app is brought back from the background). Non-activity windows from packages
        // without an icon (Edge panel, screenshot toolbar, keyboards) are overlays: ignore.
        val cls = event.className?.toString()
        if (!isActivity(pkg, cls) && !isLaunchWindow(pkg, cls)) return
        if (pkg == blockedPkg) {
            showBlock(pkg, blockedReason) // re-assert; never counts an opening
            return
        }
        onFront(pkg)
    }

    private val activityCache = HashMap<String, Boolean>()

    private fun isActivity(pkg: String, cls: String?): Boolean {
        if (cls.isNullOrEmpty()) return false
        val key = "$pkg/$cls"
        return activityCache.getOrPut(key) {
            try {
                packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private val launchableCache = HashMap<String, Boolean>()

    private val homePkg: String? by lazy {
        packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
    }

    /**
     * The starting (splash) window Android shows while an app launches or returns from the
     * background is reported as a plain FrameLayout, often with no activity event after it.
     * Count it for normal apps, but not for the launcher (its drawer/search panels are not
     * app switches).
     */
    private fun isLaunchWindow(pkg: String, cls: String?): Boolean {
        if (cls != "android.widget.FrameLayout" || pkg == homePkg) return false
        return launchableCache.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null }
    }

    private fun resumeFront() {
        if (currentPkg != null) return
        val pkg = lastFrontPkg ?: return
        store.rule(pkg)?.let { enter(it, System.currentTimeMillis()) }
    }

    private fun onFront(pkg: String) {
        if (pkg == currentPkg) return // another window of the same app
        val now = System.currentTimeMillis()
        leaveCurrent(now)
        lastFrontPkg = pkg
        if (pkg != blockedPkg) blockedPkg = null
        val rule = store.rule(pkg) ?: return
        enter(rule, now)
    }

    private fun enter(rule: AppRule, now: Long) {
        val pkg = rule.packageName
        val d = RuleEngine.onEnter(rule, store.state(pkg), now, store.gapSeconds, ZoneId.systemDefault())
        store.saveState(pkg, d.state)
        when (d) {
            is Decision.Allow -> {
                currentPkg = pkg
                enteredAt = now
                schedule(d)
            }
            is Decision.Block -> {
                currentPkg = null
                showBlock(pkg, d.reason)
            }
        }
    }

    private fun schedule(d: Decision.Allow) {
        cancelTimer()
        val session = d.msUntilSessionEnd
        val lock = d.msUntilLockStart
        val (delay, reason) = when {
            session != null && (lock == null || session <= lock) -> session to BlockReason.SESSION_OVER
            lock != null -> lock to BlockReason.LOCK_WINDOW
            else -> return
        }
        val r = Runnable { onTimer(reason) }
        timer = r
        handler.postDelayed(r, delay.coerceAtLeast(0L) + 250L)
    }

    private fun onTimer(reason: BlockReason) {
        timer = null
        val pkg = currentPkg ?: return
        val rule = store.rule(pkg) ?: return
        val now = System.currentTimeMillis()
        var s = store.state(pkg) ?: return
        s = RuleEngine.onLeave(rule, s, enteredAt, now)
        if (reason == BlockReason.SESSION_OVER) s = RuleEngine.onSessionLimit(s)
        store.saveState(pkg, s)
        currentPkg = null
        showBlock(pkg, reason)
    }

    private fun leaveCurrent(now: Long) {
        val pkg = currentPkg ?: return
        cancelTimer()
        currentPkg = null
        val rule = store.rule(pkg) ?: return
        val s = store.state(pkg) ?: return
        store.saveState(pkg, RuleEngine.onLeave(rule, s, enteredAt, now))
    }

    private fun cancelTimer() {
        timer?.let(handler::removeCallbacks)
        timer = null
    }

    private var reassertCount = 0
    private var reassertWindowStart = 0L

    /**
     * Called when the block screen goes away without Close/Home/unlock, and shortly after
     * every block. An app that finishes launching after the block screen can end up on
     * top of it without sending any new event; if the app is still blocked and nothing
     * else came to the front, show the block again. Capped, and skipped with screen off.
     */
    fun onBlockHidden(pkg: String) {
        handler.postDelayed({ reassert(pkg) }, 500L)
    }

    private fun reassert(pkg: String) {
        if (blockedPkg != pkg || BlockActivity.visible) return
        if (!getSystemService(PowerManager::class.java).isInteractive) return
        val now = System.currentTimeMillis()
        if (now - reassertWindowStart > 10_000L) { reassertWindowStart = now; reassertCount = 0 }
        if (reassertCount++ >= 5) return
        launchBlock(pkg, blockedReason)
    }

    private fun showBlock(pkg: String, reason: BlockReason) {
        launchBlock(pkg, reason)
        handler.postDelayed({ reassert(pkg) }, 800L)
    }

    private fun launchBlock(pkg: String, reason: BlockReason) {
        blockedPkg = pkg
        blockedReason = reason
        val i = Intent(this, BlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(BlockActivity.EXTRA_PKG, pkg)
            .putExtra(BlockActivity.EXTRA_REASON, reason.name)
        startActivity(i)
    }

    /** Called by BlockActivity after a successful PIN + confirmation. */
    fun onUnlocked(pkg: String) {
        if (blockedPkg == pkg) blockedPkg = null
    }

    /** Rules may have changed in the UI: re-check the app on screen, if any. */
    fun onRulesChanged() {
        val pkg = currentPkg ?: return
        if (store.rule(pkg) == null) { cancelTimer(); currentPkg = null }
    }

    private fun refreshIgnored() {
        val imes = try {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .enabledInputMethodList.map { it.packageName }
        } catch (_: Exception) { emptyList() }
        ignored = setOf(packageName, "com.android.systemui", "android") + imes
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, "LockTime is active", NotificationManager.IMPORTANCE_MIN)
            .apply { setShowBadge(false); description = "Keeps LockTime running in the background" }
        nm.createNotificationChannel(ch)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("LockTime is active")
            .setContentText("Your app limits are being applied")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not go foreground; continuing as plain accessibility service", e)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        cancelTimer()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LockTime"
        private const val CHANNEL = "active"
        private const val NOTIF_ID = 1

        @Volatile var instance: LockService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, LockService::class.java)
            val list = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
