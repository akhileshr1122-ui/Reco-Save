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

    // ---------- phone-to-phone sync ----------

    /** The link secret, as its code. Null when this phone isn't linked. */
    var syncCode: String?
        get() = sp.getString("sync_code", null)
        set(v) = sp.edit().putString("sync_code", v).apply()

    /** Send what this phone saves to the linked phone. */
    var syncSend: Boolean
        get() = sp.getBoolean("sync_send", false)
        set(v) = sp.edit().putBoolean("sync_send", v).apply()

    /** Also send chats from other apps, not only texts. */
    var syncAllChats: Boolean
        get() = sp.getBoolean("sync_all_chats", false)
        set(v) = sp.edit().putBoolean("sync_all_chats", v).apply()

    /** Show what the linked phone sends. */
    var syncReceive: Boolean
        get() = sp.getBoolean("sync_receive", false)
        set(v) = sp.edit().putBoolean("sync_receive", v).apply()

    /** Shown on the other phone next to this phone's messages. */
    var syncName: String
        get() = sp.getString("sync_name", null) ?: android.os.Build.MODEL
        set(v) = sp.edit().putString("sync_name", v).apply()

    /** Newest saved message already sent; -1 means sending hasn't started (it then starts from now). */
    var syncSentUpTo: Long
        get() = sp.getLong("sync_sent_up_to", -1L)
        set(v) = sp.edit().putLong("sync_sent_up_to", v).apply()

    /** Random id of this phone, so a phone skips its own messages when it receives. */
    val deviceId: String
        get() = sp.getString("device_id", null) ?: java.util.UUID.randomUUID().toString().also {
            sp.edit().putString("device_id", it).apply()
        }

    var setupSeen: Boolean
        get() = sp.getBoolean("setup_seen", false)
        set(v) = sp.edit().putBoolean("setup_seen", v).apply()
}
