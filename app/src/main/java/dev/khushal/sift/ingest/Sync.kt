package dev.khushal.sift.ingest

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.notify.BillReminders
import dev.khushal.sift.notify.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ImportState {
    data object Idle : ImportState

    /** First launch: the newest messages are being sorted so the inbox can open. */
    data class Quick(val count: Int) : ImportState

    /** The rest of the history is being sorted while you use the app. */
    data class Background(val done: Int, val total: Int) : ImportState
}

/** Copies anything new from the system SMS/MMS store into Sift's encrypted database. */
object Sync {
    /** How many of the newest SMS are sorted before the inbox opens. */
    private const val QUICK = 200

    private val mutex = Mutex()
    // Not tied to a screen, so the history import keeps going when you leave the app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state

    fun hasSmsPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Starts a sync unless one is already running. */
    fun start(context: Context, full: Boolean = false) {
        val app = context.applicationContext
        // The first import and full re-imports can take minutes: hand them to a foreground worker.
        if (full || !Prefs(app).imported) { Work.importNow(app, full); return }
        if (job?.isActive == true) return
        job = scope.launch { run(app) }
    }

    /** Called by [ImportWorker]. */
    suspend fun runNow(context: Context, full: Boolean) { if (full) resync(context) else run(context) }

    /**
     * The first run imports your history silently: newest [QUICK] SMS first, then
     * everything else. Later runs treat anything that arrived in the last few minutes
     * as a new message (notify + AI).
     */
    suspend fun run(context: Context, showQuick: Boolean = true) = mutex.withLock {
        if (!hasSmsPermission(context)) return@withLock
        val prefs = Prefs(context)
        if (!prefs.imported) importHistory(context, prefs, showQuick) else syncNew(context, prefs)
        // Bills found just now may already be due soon; don't wait for the twice-daily check.
        BillReminders.check(context)
        Logos.resolveDomains(context)
    }

    private suspend fun importHistory(context: Context, prefs: Prefs, showQuick: Boolean) {
        // Messages imported now go through the extractors as they're stored.
        if (SiftDb.get(context).dao().inboundCount() == 0) prefs.extractVersion = Extract.VERSION
        try {
            if (showQuick) {
                _state.value = ImportState.Quick(0)
                var quick = 0
                ProviderReader.sms(context, afterId = 0, batchSize = 50, newestFirst = true, limit = QUICK) { batch ->
                    Pipeline.ingest(context, batch, live = false)
                    quick += batch.size
                    _state.value = ImportState.Quick(quick)
                }
            }

            // Everything, oldest first. The quick batch is skipped by dedupe, but still counts as done.
            val total = ProviderReader.smsCount(context) + runCatching { ProviderReader.mmsCount(context) }.getOrDefault(0)
            var done = 0
            var lastSms = 0L
            var lastMms = 0L
            fun progress(done: Int) {
                _state.value = ImportState.Background(done, total)
                Activity.update(Activity.IMPORT, "Sorting older messages", done, total)
            }
            progress(0)
            ProviderReader.sms(context, afterId = 0, batchSize = 250) { batch ->
                Pipeline.ingest(context, batch, live = false)
                lastSms = maxOf(lastSms, batch.maxOf { it.providerId ?: 0 })
                done += batch.size
                progress(done)
            }
            runCatching {
                ProviderReader.mms(context, afterId = 0) { batch ->
                    Pipeline.ingest(context, batch, live = false)
                    lastMms = maxOf(lastMms, batch.maxOf { it.providerId ?: 0 })
                    done += batch.size
                    progress(done)
                }
            }

            // Re-run once now that every reply is known, so people you've texted count as Personal.
            Activity.update(Activity.IMPORT, "Finishing up")
            Pipeline.reclassifyAll(context)
            Extract.reconcile(context)
            prefs.lastSmsId = maxOf(prefs.lastSmsId, lastSms)
            prefs.lastMmsId = maxOf(prefs.lastMmsId, lastMms)
            // Only marked done at the end: if the app dies midway, the next launch picks up (deduped).
            prefs.imported = true
        } finally {
            _state.value = ImportState.Idle
            Activity.end(Activity.IMPORT)
        }
        Extract.backfill(context)
        if (prefs.aiReady) Work.runAi(context, expedited = false, limit = 300)
    }

    private suspend fun syncNew(context: Context, prefs: Prefs) {
        val liveSince = System.currentTimeMillis() - 10 * 60_000
        suspend fun handle(batch: List<RawMessage>) {
            val (fresh, old) = batch.partition { it.inbound && it.date > liveSince }
            Pipeline.ingest(context, old, live = false)
            Pipeline.ingest(context, fresh, live = true)
        }
        ProviderReader.sms(context, prefs.lastSmsId) { batch ->
            handle(batch)
            prefs.lastSmsId = maxOf(prefs.lastSmsId, batch.maxOf { it.providerId ?: 0 })
        }
        runCatching {
            ProviderReader.mms(context, prefs.lastMmsId) { batch ->
                handle(batch)
                prefs.lastMmsId = maxOf(prefs.lastMmsId, batch.maxOf { it.providerId ?: 0 })
            }
        }
        Notifier.notifyPending(context)
        Extract.backfill(context)
    }

    /** Re-reads everything in the background (deduped, so nothing doubles). */
    private suspend fun resync(context: Context) {
        Prefs(context).imported = false
        run(context, showQuick = false)
    }
}
