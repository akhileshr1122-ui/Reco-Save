package com.haloapps.reco.capture

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import com.haloapps.reco.data.MessageStore
import com.haloapps.reco.data.SmsItem
import com.haloapps.reco.util.Permissions
import com.haloapps.reco.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads texts straight from the phone's SMS inbox. Android 15+ hides one-time codes from apps that
 * read notifications, so the inbox is the only way to keep OTP texts. The first run imports every
 * text on the phone; after that Reco re-reads the last two days whenever the inbox changes.
 * (Reco targets Android 15, so Android 17's 3-hour OTP hold for apps targeting Android 17 does not apply.)
 */
class SmsSync(private val ctx: Context, private val store: MessageStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var debounce: Job? = null
    private val names = HashMap<String, String>()

    fun start() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = syncSoon()
        }
        runCatching { ctx.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer) }
        syncSoon(0)
    }

    fun syncSoon(delayMs: Long = 1500) {
        debounce?.cancel()
        debounce = scope.launch {
            delay(delayMs)
            sync()
        }
    }

    suspend fun sync() = lock.withLock {
        if (!Permissions.smsAccess(ctx)) return@withLock
        val prefs = Prefs(ctx)
        val since = prefs.smsSyncedUntil
        val from = if (since <= 0L) 0L else since - 2 * DAY_MS
        val pkg = defaultSmsPackage()
        var newest = since
        val batch = ArrayList<SmsItem>()

        runCatching {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(from.toString()),
                "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                val iAddress = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val iBody = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val iDate = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val iType = c.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                while (c.moveToNext()) {
                    val outgoing = when (c.getInt(iType)) {
                        Telephony.Sms.MESSAGE_TYPE_INBOX -> false
                        Telephony.Sms.MESSAGE_TYPE_SENT -> true
                        else -> continue // drafts, outbox, failed
                    }
                    val address = c.getString(iAddress)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val body = c.getString(iBody)?.takeIf { it.isNotBlank() } ?: continue
                    val date = c.getLong(iDate)
                    batch += SmsItem(nameFor(address), body, date, outgoing, pkg)
                    if (date > newest) newest = date
                    if (batch.size >= 200) {
                        store.saveSms(batch); batch.clear()
                    }
                }
            }
        }
        if (batch.isNotEmpty()) store.saveSms(batch)
        if (newest > since) prefs.smsSyncedUntil = newest
    }

    fun defaultSmsPackage(): String? = runCatching { Telephony.Sms.getDefaultSmsPackage(ctx) }.getOrNull()

    /** Contact name when Reco may read contacts; otherwise the number or sender ID (e.g. "VM-HDFCBK"). */
    fun nameFor(address: String): String {
        if (!Permissions.contactsAccess(ctx)) return address
        synchronized(names) { names[address]?.let { return it } }
        val name = runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: address
        synchronized(names) { names[address] = name }
        return name
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
