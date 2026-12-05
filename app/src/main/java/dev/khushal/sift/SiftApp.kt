package dev.khushal.sift

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import dev.khushal.sift.ingest.Sync
import dev.khushal.sift.ingest.Work
import dev.khushal.sift.notify.BillReminders
import dev.khushal.sift.notify.Notifier

class SiftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.init(this)
        Notifier.ensureChannels(this)
        if (Sync.hasSmsPermission(this)) startWatching()
    }

    private var watching = false

    /** While the app process is alive, react to provider changes (sent messages, MMS downloads). */
    fun startWatching() {
        if (watching) return
        watching = true
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = Work.syncSoon(this@SiftApp, delaySeconds = 3)
        }
        runCatching {
            contentResolver.registerContentObserver(Uri.parse("content://sms"), true, observer)
            contentResolver.registerContentObserver(Uri.parse("content://mms"), true, observer)
        }
        Work.schedulePeriodicSync(this)
        BillReminders.schedule(this)
    }
}
