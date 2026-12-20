package com.haloapps.reco.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.haloapps.reco.RecoApp
import com.haloapps.reco.capture.ChatExportImporter
import com.haloapps.reco.data.ChatSummary
import com.haloapps.reco.data.ImportResult
import com.haloapps.reco.data.MediaItem
import com.haloapps.reco.data.Message
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PickerApp(val pkg: String, val name: String)

class RecoViewModel(app: Application) : AndroidViewModel(app) {
    private val appCtx = app as RecoApp
    private val dao = appCtx.db.dao()
    val prefs = Prefs(app)

    val chats: StateFlow<List<ChatSummary>> =
        dao.chats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deleted: StateFlow<List<Message>> =
        dao.deletedMessages().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val media: StateFlow<List<MediaItem>> =
        dao.media().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messageCount: StateFlow<Int> =
        dao.messageCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val mediaCount: StateFlow<Int> =
        dao.mediaCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** Chat apps shown in More: known chat apps installed on this phone, plus any app Reco has saved from. */
    val pickerApps: StateFlow<List<PickerApp>> = dao.savedPackages()
        .map { saved -> buildPickerApps(saved) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _blocked = MutableStateFlow(prefs.blockedApps)
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

    fun setAppEnabled(pkg: String, enabled: Boolean) {
        prefs.setAppEnabled(pkg, enabled)
        _blocked.value = prefs.blockedApps
    }

    private fun buildPickerApps(saved: List<String>): List<PickerApp> {
        val pm = getApplication<Application>().packageManager
        val pkgs = LinkedHashSet<String>()
        Packages.KNOWN.keys.forEach { pkgs += it }
        pkgs += saved
        return pkgs.mapNotNull { pkg ->
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            PickerApp(pkg, pm.getApplicationLabel(info).toString())
        }
    }

    /** Newest incoming messages, used for the "Latest code" card. */
    val latestIncoming: StateFlow<List<Message>> =
        dao.latestIncoming().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun syncSms() = appCtx.sms.syncSoon(0)

    private val query = MutableStateFlow("")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val searchResults: StateFlow<List<Message>> = query
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else dao.search(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setQuery(q: String) { query.value = q }

    fun messagesIn(app: String, chat: String): Flow<List<Message>> = dao.messagesIn(app, chat)

    private val _importStatus = MutableStateFlow<String?>(null)
    val importStatus: StateFlow<String?> = _importStatus.asStateFlow()
    fun clearImportStatus() { _importStatus.value = null }

    fun importExports(uris: List<Uri>) = viewModelScope.launch {
        _importStatus.value = "Importing…"
        var added = 0; var flagged = 0; var files = 0
        withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            for (uri in uris) {
                val name = displayName(uri)
                val parsed = runCatching {
                    resolver.openInputStream(uri)?.use { ChatExportImporter.parse(it, name) }
                }.getOrNull() ?: continue
                val r: ImportResult = appCtx.store.import(parsed.messages)
                added += r.added; flagged += r.deletedFlagged; files++
            }
        }
        _importStatus.value = when {
            files == 0 -> "Could not read that file. Export a chat as a .txt from WhatsApp and try again."
            else -> "Imported $added message(s) from $files file(s)" +
                if (flagged > 0) ", flagged $flagged as deleted." else "."
        }
    }

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        resolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) return c.getString(i)
        }
        return uri.lastPathSegment ?: "chat.txt"
    }

    fun rescanMedia() = viewModelScope.launch(Dispatchers.IO) { appCtx.media.scan() }

    fun deleteChat(app: String, chat: String) = viewModelScope.launch(Dispatchers.IO) { dao.deleteChat(app, chat) }

    fun clearAll() = viewModelScope.launch(Dispatchers.IO) {
        dao.clearMessages(); dao.clearMedia()
    }
}
