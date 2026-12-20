package com.haloapps.reco.capture

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.view.accessibility.AccessibilityEvent
import com.haloapps.reco.RecoApp
import com.haloapps.reco.util.Packages
import kotlinx.coroutines.launch
import java.io.File

/**
 * Reads the chat open on screen in the chat apps listed in res/xml/screen_reader.xml, so messages
 * you read inside the app (which never make a notification), your own replies, and older messages
 * you scroll up to are saved too. It waits until the screen settles, then reads it once.
 */
class ScreenReaderService : AccessibilityService() {
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    @Volatile private var pendingPkg: String? = null
    private val read = Runnable { capture() }

    override fun onServiceConnected() {
        thread = HandlerThread("reco-screen").apply { start() }
        worker = Handler(thread.looper)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (!::worker.isInitialized) return
        if (pkg in RecoApp.instance.prefs.blockedApps) return
        pendingPkg = pkg
        worker.removeCallbacks(read)
        worker.postDelayed(read, SETTLE_MS)
    }

    private fun capture() {
        val pkg = pendingPkg ?: return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        if (root.packageName?.toString() != pkg) return
        val bounds = Rect().also { root.getBoundsInScreen(it) }
        val app = RecoApp.instance

        if (System.currentTimeMillis() < app.prefs.layoutRecordUntil) saveLayout(pkg, root, bounds.bottom)

        val chat = runCatching { ScreenParser.parse(root, pkg, bounds.right, bounds.bottom) }.getOrNull() ?: return
        val label = Packages.label(this, pkg)
        app.appScope.launch { app.store.saveScreen(label, chat) }
    }

    /**
     * Keeps the newest layout of each app's open chat (a screen with a typing box) and, separately,
     * of its other screens (chat list and so on), so leaving a chat for the list doesn't overwrite
     * the chat layout the reader needs.
     */
    private fun saveLayout(pkg: String, root: android.view.accessibility.AccessibilityNodeInfo, height: Int) {
        runCatching {
            val dir = File(filesDir, LAYOUT_DIR).apply { mkdirs() }
            val kind = if (ScreenParser.hasTypingBox(root, height)) "chat" else "other"
            File(dir, "$pkg-$kind.txt").writeText(ScreenParser.dump(root))
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        if (::thread.isInitialized) thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: ScreenReaderService? = null

        /** Switches the screen reader off from inside Reco. False if it isn't running. */
        fun turnOff(): Boolean {
            val s = instance ?: return false
            return runCatching { s.disableSelf(); instance = null; true }.getOrDefault(false)
        }

        private const val SETTLE_MS = 700L
        const val LAYOUT_DIR = "screen_layouts"
    }
}
