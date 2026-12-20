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

        if (System.currentTimeMillis() < app.prefs.layoutRecordUntil) saveLayout(pkg, root)

        val chat = runCatching { ScreenParser.parse(root, pkg, bounds.right, bounds.bottom) }.getOrNull() ?: return
        val label = Packages.label(this, pkg)
        app.appScope.launch { app.store.saveScreen(label, chat) }
    }

    /** Keeps the newest screen layout per app, so the reader can be tuned to that app. */
    private fun saveLayout(pkg: String, root: android.view.accessibility.AccessibilityNodeInfo) {
        runCatching {
            val dir = File(filesDir, LAYOUT_DIR).apply { mkdirs() }
            File(dir, "$pkg.txt").writeText(ScreenParser.dump(root))
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (::thread.isInitialized) thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        private const val SETTLE_MS = 700L
        const val LAYOUT_DIR = "screen_layouts"
    }
}
