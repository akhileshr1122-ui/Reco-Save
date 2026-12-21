package com.haloapps.reco.sync

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.haloapps.reco.BuildConfig
import com.haloapps.reco.capture.Alerts
import com.haloapps.reco.data.Message
import com.haloapps.reco.data.MessageStore
import com.haloapps.reco.data.RecoDao
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Prefs
import com.haloapps.reco.util.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Sends what Reco saves on one phone to a linked phone, through the Reco Sync Firebase project.
 * Each message is scrambled with the link's key before it leaves the phone (see LinkCrypto).
 * The receiving phone saves it, then deletes it from Firebase, so Firebase only holds a message
 * until the other phone has it. Nothing is sent unless "Send" is switched on.
 */
class SyncManager(private val ctx: Context, private val dao: RecoDao, private val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendLock = Mutex()
    private var watchJob: Job? = null
    private var listener: ListenerRegistration? = null
    private var db: FirebaseFirestore? = null

    private val _status = MutableStateFlow("")
    /** One line for More: the last thing sync did, or what went wrong. */
    val status: StateFlow<String> = _status.asStateFlow()

    /** False when this build was made without the Reco Sync Firebase settings. */
    val configured: Boolean = BuildConfig.FIREBASE_API_KEY.isNotEmpty()

    private val secret: ByteArray? get() = prefs.syncCode?.let(LinkCrypto::fromCode)

    /** Starts or stops sending and receiving to match the switches. Safe to call any time. */
    @OptIn(FlowPreview::class)
    fun refresh() {
        if (!configured || secret == null) {
            stopAll(); return
        }
        if (prefs.syncSend) {
            if (watchJob == null) {
                watchJob = scope.launch {
                    // Sending starts with what is saved from now on, not the whole history.
                    if (prefs.syncSentUpTo < 0) prefs.syncSentUpTo = dao.maxId()
                    // Every time a message is saved, send what's new.
                    dao.messageCount().debounce(1500).collect { sendPending() }
                }
            }
        } else {
            watchJob?.cancel(); watchJob = null
        }
        if (prefs.syncReceive) startReceiving() else stopReceiving()
    }

    fun stopAll() {
        watchJob?.cancel(); watchJob = null
        stopReceiving()
    }

    private suspend fun firestore(): FirebaseFirestore {
        db?.let { return it }
        val app = FirebaseApp.getApps(ctx).firstOrNull { it.name == APP_NAME } ?: FirebaseApp.initializeApp(
            ctx,
            FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .build(),
            APP_NAME,
        )
        val auth = FirebaseAuth.getInstance(app)
        if (auth.currentUser == null) auth.signInAnonymously().await()
        return FirebaseFirestore.getInstance(app).also { db = it }
    }

    private fun shouldSend(m: Message): Boolean =
        prefs.syncAllChats || m.app == MessageStore.SMS_APP || m.pkg in Packages.SMS_APPS

    private suspend fun sendPending() = sendLock.withLock {
        val key = secret ?: return
        if (!prefs.syncSend) return
        try {
            val col = firestore().collection("links").document(LinkCrypto.linkId(key)).collection("messages")
            var sent = 0
            while (true) {
                val batch = dao.savedAfter(prefs.syncSentUpTo, 100)
                if (batch.isEmpty()) break
                for (m in batch) {
                    if (shouldSend(m)) {
                        val sealed = LinkCrypto.seal(key, payload(m).toString().toByteArray())
                        val docId = LinkCrypto.hex(LinkCrypto.sha256((prefs.deviceId + "|" + m.dedupeKey).toByteArray())).take(40)
                        val write = col.document(docId).set(
                            mapOf(
                                "d" to prefs.deviceId,
                                "t" to FieldValue.serverTimestamp(),
                                "c" to Base64.encodeToString(sealed, Base64.NO_WRAP),
                            )
                        )
                        // A refusal throws and stops here, so the message is tried again later. With no
                        // connection the wait runs out instead: Firestore keeps the write on the phone
                        // and sends it as soon as there is a connection.
                        withTimeoutOrNull(10_000) { write.await() }
                        sent++
                    }
                    prefs.syncSentUpTo = m.id
                }
            }
            if (sent > 0) _status.value = "Sent $sent ${if (sent == 1) "message" else "messages"}"
        } catch (e: Exception) {
            Log.w(TAG, "send failed: ${e.javaClass.simpleName}")
            _status.value = "Couldn't send: ${e.javaClass.simpleName}"
        }
    }

    private fun payload(m: Message) = JSONObject().apply {
        put("app", m.app)
        put("chat", m.chat)
        put("sender", m.sender ?: JSONObject.NULL)
        put("text", m.text)
        put("sentAt", m.sentAt)
        put("isGroup", m.isGroup)
        put("outgoing", m.outgoing)
        put("pkg", m.pkg ?: JSONObject.NULL)
        put("from", prefs.syncName)
    }

    private fun startReceiving() {
        if (listener != null) return
        val key = secret ?: return
        scope.launch {
            try {
                val col = firestore().collection("links").document(LinkCrypto.linkId(key)).collection("messages")
                if (listener != null || !prefs.syncReceive) return@launch
                listener = col.addSnapshotListener { snap, err ->
                    if (err != null) {
                        _status.value = "Couldn't receive: ${err.code}"
                        return@addSnapshotListener
                    }
                    val docs = snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.map { it.document }
                        ?: return@addSnapshotListener
                    scope.launch {
                        var added = 0
                        for (doc in docs) {
                            if (doc.getString("d") == prefs.deviceId) continue // this phone's own message
                            val sealed = doc.getString("c")?.let { Base64.decode(it, Base64.NO_WRAP) } ?: continue
                            val plain = LinkCrypto.open(key, sealed) ?: continue
                            val m = fromPayload(JSONObject(String(plain)), doc.id) ?: continue
                            val id = dao.insert(m)
                            if (id > 0) {
                                added++
                                if (!m.outgoing) Alerts.linkedMessage(ctx, m.copy(id = id))
                            }
                            // Saved here: take it off Firebase.
                            runCatching { doc.reference.delete() }
                        }
                        if (added > 0) _status.value = "Received $added ${if (added == 1) "message" else "messages"}"
                    }
                }
                _status.value = "Waiting for messages"
            } catch (e: Exception) {
                Log.w(TAG, "receive failed: ${e.javaClass.simpleName}")
                _status.value = "Couldn't connect: ${e.javaClass.simpleName}"
            }
        }
    }

    private fun stopReceiving() {
        listener?.remove(); listener = null
    }

    private fun fromPayload(p: JSONObject, docId: String): Message? {
        val text = p.optString("text").takeIf { it.isNotBlank() } ?: return null
        val sentAt = p.optLong("sentAt", System.currentTimeMillis())
        val from = p.optString("from").ifBlank { "linked phone" }
        return Message(
            app = "${p.optString("app")} · $from",
            chat = p.optString("chat").ifBlank { "Unknown" },
            sender = if (p.isNull("sender")) null else p.optString("sender"),
            text = text,
            textNorm = Text.norm(text),
            sentAt = sentAt,
            notifTs = null,
            minuteKey = Text.minuteKey(sentAt),
            source = "sync",
            isGroup = p.optBoolean("isGroup"),
            savedAt = System.currentTimeMillis(),
            dedupeKey = "sync|$docId",
            pkg = if (p.isNull("pkg")) null else p.optString("pkg"),
            outgoing = p.optBoolean("outgoing"),
        )
    }

    companion object {
        private const val TAG = "Reco"
        private const val APP_NAME = "reco-sync"
    }
}
