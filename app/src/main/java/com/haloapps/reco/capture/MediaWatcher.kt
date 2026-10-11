package com.haloapps.reco.capture

import android.content.Context
import android.os.Environment
import com.haloapps.reco.data.MediaItem
import com.haloapps.reco.data.RecoDao
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Permissions
import com.haloapps.reco.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Keeps copies of WhatsApp media. WhatsApp writes received photos, videos and voice notes to a
 * shared media folder on the phone (Android/media/com.whatsapp/...). Reco copies each new file into
 * its own storage, so a photo the sender later deletes for everyone stays on the phone, and it notes
 * when the original file later disappears.
 *
 * This only reads WhatsApp's shared media folder — not WhatsApp's private data.
 */
class MediaWatcher(private val context: Context, private val dao: RecoDao) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val scanLock = Mutex()
    private var debounce: Job? = null

    private val dest = File(context.filesDir, "media").apply { mkdirs() }

    fun start() {
        scope.launch {
            scan()
            while (isActive) {
                delay(15 * 60 * 1000L) // periodic safety net
                scan()
            }
        }
    }

    /** Called right after a WhatsApp notification; media often lands a moment later. */
    fun scanSoon() {
        debounce?.cancel()
        debounce = scope.launch {
            delay(4000)
            scan()
        }
    }

    private fun mediaRoots(): List<Pair<String, File>> {
        val ext = Environment.getExternalStorageDirectory()
        val roots = mutableListOf<Pair<String, File>>()
        for (pkg in Packages.ALL) {
            val label = Packages.label(pkg)
            roots += label to File(ext, "Android/media/$pkg/WhatsApp/Media")
            roots += label to File(ext, "Android/media/$pkg/WhatsApp Business/Media")
        }
        // Pre-scoped-storage location used by older WhatsApp installs.
        roots += "WhatsApp" to File(ext, "WhatsApp/Media")
        return roots.filter { it.second.isDirectory }
    }

    suspend fun scan() = scanLock.withLock {
        if (!Permissions.mediaAccess(context) || !Prefs(context).saveMedia) return
        try {
            val seen = HashSet<String>()
            for ((app, root) in mediaRoots()) {
                root.listFiles()?.forEach { folder ->
                    if (!folder.isDirectory) return@forEach
                    val kind = kindOf(folder.name)
                    collect(folder, app, kind, seen)
                }
            }
            flagMissing(seen)
        } catch (_: Exception) {
            // Storage can be unavailable; try again on the next scan.
        }
    }

    private suspend fun collect(dir: File, app: String, kind: String, seen: MutableSet<String>, depth: Int = 0) {
        if (depth > 3) return
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (f.isDirectory) {
                if (f.name.equals("Sent", true) || f.name.equals("Private", true)) continue
                collect(f, app, kind, seen, depth + 1)
                continue
            }
            if (f.name.startsWith(".") || f.name.endsWith(".nomedia") || f.length() == 0L) continue
            val path = f.absolutePath
            seen += path
            if (dao.mediaByOriginal(path) != null) continue
            copy(f, app, kind)
        }
    }

    private suspend fun copy(src: File, app: String, kind: String) {
        try {
            val out = uniqueDest(src.name)
            src.inputStream().use { input -> out.outputStream.use { input.copyTo(it) } }
            dao.insertMedia(
                MediaItem(
                    app = app, originalPath = src.absolutePath, savedPath = out.file.absolutePath,
                    name = src.name, kind = kind, size = src.length(),
                    originalModified = src.lastModified(), savedAt = System.currentTimeMillis(),
                )
            )
        } catch (_: Exception) {
        }
    }

    private class Dest(val file: File) {
        val outputStream get() = file.outputStream()
    }

    private fun uniqueDest(name: String): Dest {
        var out = File(dest, name)
        var i = 1
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        while (out.exists()) {
            out = File(dest, "$base($i)$ext"); i++
        }
        return Dest(out)
    }

    /** Anything Reco had copied whose original is no longer in WhatsApp's folder: deleted on the phone. */
    private suspend fun flagMissing(seenNow: Set<String>) {
        val recent = dao.recentPresentMedia(System.currentTimeMillis() - 400L * 24 * 60 * 60 * 1000)
        val now = System.currentTimeMillis()
        for (m in recent) {
            if (m.originalPath !in seenNow && !File(m.originalPath).exists()) {
                dao.markMediaGone(m.id, now)
            }
        }
    }

    private fun kindOf(folder: String): String {
        val f = folder.lowercase()
        return when {
            "image" in f -> "image"
            "video" in f -> "video"
            "gif" in f -> "gif"
            "voice" in f -> "voice"
            "audio" in f -> "audio"
            "document" in f -> "document"
            "sticker" in f -> "sticker"
            else -> "other"
        }
    }
}
