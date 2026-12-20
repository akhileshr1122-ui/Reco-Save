package com.haloapps.reco.util

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("reco", Context.MODE_PRIVATE)

    var saveMedia: Boolean
        get() = sp.getBoolean("save_media", true)
        set(v) = sp.edit().putBoolean("save_media", v).apply()

    var alertOnDelete: Boolean
        get() = sp.getBoolean("alert_on_delete", true)
        set(v) = sp.edit().putBoolean("alert_on_delete", v).apply()

    /** Apps the user switched off in More. Every other chat app is saved. */
    var blockedApps: Set<String>
        get() = sp.getStringSet("blocked_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("blocked_apps", v.toSet()).apply()

    fun setAppEnabled(pkg: String, enabled: Boolean) {
        blockedApps = if (enabled) blockedApps - pkg else blockedApps + pkg
    }

    var setupSeen: Boolean
        get() = sp.getBoolean("setup_seen", false)
        set(v) = sp.edit().putBoolean("setup_seen", v).apply()
}
