package com.locktime.logic

import com.locktime.data.AppRule
import com.locktime.data.AppState
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class BlockReason { LOCK_WINDOW, OPENINGS_USED, SESSION_OVER }

sealed class Decision {
    abstract val state: AppState

    data class Allow(
        override val state: AppState,
        val msUntilSessionEnd: Long?,
        val msUntilLockStart: Long?,
    ) : Decision()

    data class Block(override val state: AppState, val reason: BlockReason) : Decision()
}

/** Pure rule logic. No Android dependencies, no side effects. */
object RuleEngine {
    const val SESSION_GRACE_MS = 30_000L
    /** After "Yes, open it" the app must reach the front within this time. */
    const val UNLOCK_HANDOFF_MS = 10_000L

    fun today(now: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    /** Today's state, lazily reset at local midnight. */
    fun current(prev: AppState?, now: Long, zone: ZoneId): AppState {
        val day = today(now, zone)
        return prev?.takeIf { it.day == day } ?: AppState.fresh(day)
    }

    fun onEnter(rule: AppRule, prev: AppState?, now: Long, gapSeconds: Int, zone: ZoneId): Decision {
        var s = current(prev, now, zone)
        val sessionMs = rule.sessionMinutes * 60_000L
        val grace = if (rule.sessionMinutes > 0) SESSION_GRACE_MS else gapSeconds * 1_000L

        fun remaining(st: AppState): Long? =
            if (sessionMs > 0) (sessionMs - st.sessionUsedMs).coerceAtLeast(0L) else null

        // A PIN unlock is good for exactly one visit: the app must be opened right after
        // the unlock, and the visit ends as soon as the app is left.
        if (s.unlocked) {
            val notLeftSinceUnlock = s.lastLeftAt < s.unlockGrantedAt
            if (notLeftSinceUnlock && now - s.unlockGrantedAt in 0..UNLOCK_HANDOFF_MS) {
                if (sessionMs > 0 && s.sessionUsedMs >= sessionMs) {
                    s = s.copy(unlocked = false, activeOpening = false)
                    return Decision.Block(s, BlockReason.SESSION_OVER)
                }
                // PIN-unlocked: a lock window already running is overridden for this
                // session, but one that starts later still starts on time.
                val lockTimer = if (isInLockWindow(rule, now, zone)) null else msUntilLockStart(rule, now, zone)
                return Decision.Allow(s, remaining(s), lockTimer)
            }
            // The PIN visit is over; nothing carries over from it.
            s = s.copy(unlocked = false, activeOpening = false)
        }

        val continuing = s.activeOpening && s.lastLeftAt > 0 && now - s.lastLeftAt in 0..grace

        if (isInLockWindow(rule, now, zone)) return Decision.Block(s, BlockReason.LOCK_WINDOW)

        if (continuing) {
            if (sessionMs > 0 && s.sessionUsedMs >= sessionMs) {
                return Decision.Block(s, BlockReason.SESSION_OVER)
            }
            return Decision.Allow(s, remaining(s), msUntilLockStart(rule, now, zone))
        }

        if (s.openingsUsed >= rule.maxOpenings) return Decision.Block(s, BlockReason.OPENINGS_USED)

        s = s.copy(openingsUsed = s.openingsUsed + 1, activeOpening = true, sessionUsedMs = 0L)
        return Decision.Allow(s, remaining(s), msUntilLockStart(rule, now, zone))
    }

    fun onLeave(rule: AppRule, s: AppState, enteredAt: Long, now: Long): AppState {
        val used = if (rule.sessionMinutes > 0) (now - enteredAt).coerceAtLeast(0L) else 0L
        return s.copy(sessionUsedMs = s.sessionUsedMs + used, lastLeftAt = now)
    }

    fun onSessionLimit(s: AppState): AppState = s.copy(activeOpening = false, unlocked = false)

    fun grantUnlock(s: AppState, now: Long): AppState =
        s.copy(unlocked = true, unlockGrantedAt = now, activeOpening = true, sessionUsedMs = 0L)

    private fun minuteOfDay(now: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        return t.hour * 60 + t.minute
    }

    fun isInLockWindow(rule: AppRule, now: Long, zone: ZoneId): Boolean =
        rule.lockEnabled && inWindow(minuteOfDay(now, zone), rule.lockStartMin, rule.lockEndMin)

    /** [start, end) in minutes of day; start > end crosses midnight; start == end is empty. */
    fun inWindow(m: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> m in start until end
        else -> m >= start || m < end
    }

    /** Milliseconds until the lock window next starts, or null if no window. */
    fun msUntilLockStart(rule: AppRule, now: Long, zone: ZoneId): Long? {
        if (!rule.lockEnabled || rule.lockStartMin == rule.lockEndMin) return null
        val zNow = Instant.ofEpochMilli(now).atZone(zone)
        var start: ZonedDateTime = zNow.toLocalDate()
            .atTime(rule.lockStartMin / 60, rule.lockStartMin % 60).atZone(zone)
        if (!start.isAfter(zNow)) start = start.plusDays(1)
        return start.toInstant().toEpochMilli() - now
    }

    /** True if [new] allows anything [old] did not. */
    fun isLoosening(old: AppRule, new: AppRule): Boolean {
        if (new.maxOpenings > old.maxOpenings) return true
        val oldS = old.sessionMinutes
        val newS = new.sessionMinutes
        if (oldS > 0 && (newS == 0 || newS > oldS)) return true
        if (old.lockEnabled && old.lockStartMin != old.lockEndMin) {
            for (m in 0 until 24 * 60) {
                val wasLocked = inWindow(m, old.lockStartMin, old.lockEndMin)
                val isLocked = new.lockEnabled && inWindow(m, new.lockStartMin, new.lockEndMin)
                if (wasLocked && !isLocked) return true
            }
        }
        return false
    }

    fun formatMinutes(m: Int): String = "%02d:%02d".format(m / 60, m % 60)
}
