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

    /** Newest SMS date already read from the inbox; 0 means the first full import has not run. */
    var smsSyncedUntil: Long
        get() = sp.getLong("sms_synced_until", 0L)
        set(v) = sp.edit().putLong("sms_synced_until", v).apply()

    /** While now is before this time, the screen reader keeps a copy of each chat app's layout. */
    var layoutRecordUntil: Long
        get() = sp.getLong("layout_record_until", 0L)
        set(v) = sp.edit().putLong("layout_record_until", v).apply()

    var setupSeen: Boolean
        get() = sp.getBoolean("setup_seen", false)
        set(v) = sp.edit().putBoolean("setup_seen", v).apply()
}
