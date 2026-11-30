package com.locktime.data

import org.json.JSONObject

/** A user's rule for one app. Lock times are minutes of the day (0..1439). */
data class AppRule(
    val packageName: String,
    val label: String,
    val maxOpenings: Int,
    val sessionMinutes: Int,
    val lockEnabled: Boolean,
    val lockStartMin: Int,
    val lockEndMin: Int,
    val message: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("pkg", packageName).put("label", label)
        .put("max", maxOpenings).put("session", sessionMinutes)
        .put("lockOn", lockEnabled).put("lockStart", lockStartMin).put("lockEnd", lockEndMin)
        .put("msg", message)

    companion object {
        fun fromJson(o: JSONObject) = AppRule(
            packageName = o.getString("pkg"),
            label = o.optString("label", o.getString("pkg")),
            maxOpenings = o.optInt("max", 3),
            sessionMinutes = o.optInt("session", 0),
            lockEnabled = o.optBoolean("lockOn", false),
            lockStartMin = o.optInt("lockStart", 22 * 60),
            lockEndMin = o.optInt("lockEnd", 7 * 60),
            message = o.optString("msg", PREDEFINED_MESSAGES.first()),
        )
    }
}

/** Runtime usage for one app on one calendar day ([day] = yyyy-MM-dd). */
data class AppState(
    val day: String,
    val openingsUsed: Int,
    val activeOpening: Boolean,
    val lastLeftAt: Long,
    val sessionUsedMs: Long,
    val unlocked: Boolean,
    val unlockGrantedAt: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("day", day).put("used", openingsUsed).put("active", activeOpening)
        .put("left", lastLeftAt).put("sessionMs", sessionUsedMs)
        .put("unlocked", unlocked).put("unlockAt", unlockGrantedAt)

    companion object {
        fun fresh(day: String) = AppState(day, 0, false, 0L, 0L, false, 0L)

        fun fromJson(o: JSONObject) = AppState(
            day = o.getString("day"),
            openingsUsed = o.optInt("used", 0),
            activeOpening = o.optBoolean("active", false),
            lastLeftAt = o.optLong("left", 0L),
            sessionUsedMs = o.optLong("sessionMs", 0L),
            unlocked = o.optBoolean("unlocked", false),
            unlockGrantedAt = o.optLong("unlockAt", 0L),
        )
    }
}
