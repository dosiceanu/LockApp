package com.locktime.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * All persistent data, kept in SharedPreferences as small JSON blobs.
 * Writes use commit() so counters survive the process being killed right after.
 * Process-wide singleton so the service and the UI share one cache and one change counter.
 */
@SuppressLint("ApplySharedPref")
class Store private constructor(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("locktime", Context.MODE_PRIVATE)

    private val _changes = MutableStateFlow(0)
    /** Bumped on every write; UI observes it to refresh. */
    val changes: StateFlow<Int> = _changes

    private fun bump() { _changes.value = _changes.value + 1 }

    // ---- rules ----
    fun rules(): List<AppRule> {
        val o = JSONObject(prefs.getString(KEY_RULES, "{}")!!)
        return o.keys().asSequence().map { AppRule.fromJson(o.getJSONObject(it)) }
            .sortedBy { it.label.lowercase() }.toList()
    }

    fun rule(pkg: String): AppRule? {
        val o = JSONObject(prefs.getString(KEY_RULES, "{}")!!)
        return o.optJSONObject(pkg)?.let(AppRule::fromJson)
    }

    fun saveRule(rule: AppRule) {
        val o = JSONObject(prefs.getString(KEY_RULES, "{}")!!)
        o.put(rule.packageName, rule.toJson())
        prefs.edit().putString(KEY_RULES, o.toString()).commit()
        bump()
    }

    fun removeRule(pkg: String) {
        val o = JSONObject(prefs.getString(KEY_RULES, "{}")!!)
        o.remove(pkg)
        prefs.edit().putString(KEY_RULES, o.toString()).remove(KEY_STATE_PREFIX + pkg).commit()
        bump()
    }

    // ---- per-app daily state ----
    fun state(pkg: String): AppState? =
        prefs.getString(KEY_STATE_PREFIX + pkg, null)?.let { AppState.fromJson(JSONObject(it)) }

    fun saveState(pkg: String, state: AppState) {
        prefs.edit().putString(KEY_STATE_PREFIX + pkg, state.toJson().toString()).commit()
        bump()
    }

    // ---- settings ----
    /** How long you can be away and still continue the same opening (apps without a time limit). */
    var gapSeconds: Int
        get() = when {
            prefs.contains(KEY_GAP_SECONDS) -> prefs.getInt(KEY_GAP_SECONDS, 300)
            prefs.contains(KEY_GAP_MINUTES_OLD) -> prefs.getInt(KEY_GAP_MINUTES_OLD, 5) * 60 // older versions
            else -> 300
        }
        set(v) { prefs.edit().putInt(KEY_GAP_SECONDS, v).remove(KEY_GAP_MINUTES_OLD).commit(); bump() }

    var setupDone: Boolean
        get() = prefs.getBoolean(KEY_SETUP, false)
        set(v) { prefs.edit().putBoolean(KEY_SETUP, v).commit(); bump() }

    internal fun getString(key: String): String? = prefs.getString(key, null)
    internal fun getLong(key: String): Long = prefs.getLong(key, 0L)
    internal fun getInt(key: String): Int = prefs.getInt(key, 0)
    internal fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).commit()
    }

    companion object {
        private const val KEY_RULES = "rules"
        private const val KEY_STATE_PREFIX = "state_"
        private const val KEY_GAP_MINUTES_OLD = "gap_minutes"
        private const val KEY_GAP_SECONDS = "gap_seconds"
        private const val KEY_SETUP = "setup_done"

        @Volatile private var instance: Store? = null
        fun get(context: Context): Store =
            instance ?: synchronized(this) { instance ?: Store(context).also { instance = it } }
    }
}
