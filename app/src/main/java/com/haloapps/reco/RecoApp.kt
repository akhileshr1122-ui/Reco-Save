package com.haloapps.reco

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.haloapps.reco.capture.Alerts
import com.haloapps.reco.capture.MediaWatcher
import com.haloapps.reco.capture.SmsSync
import com.haloapps.reco.data.MessageStore
import com.haloapps.reco.data.RecoDatabase
import com.haloapps.reco.sync.SyncManager
import com.haloapps.reco.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class RecoApp : Application(), ImageLoaderFactory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db: RecoDatabase by lazy { RecoDatabase.build(this) }
    val store: MessageStore by lazy { MessageStore(this, db.dao()) }
    val media: MediaWatcher by lazy { MediaWatcher(this, db.dao()) }
    val prefs: Prefs by lazy { Prefs(this) }
    val sms: SmsSync by lazy { SmsSync(this, store) }
    val sync: SyncManager by lazy { SyncManager(this, db.dao(), prefs) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Alerts.createChannel(this)
        media.start()
        sms.start()
        sync.refresh()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: RecoApp
            private set
    }
}
