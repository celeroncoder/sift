package dev.khushal.sift

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.khushal.sift.ai.AiClient
import dev.khushal.sift.ui.Appearance
import dev.khushal.sift.ui.LauncherIcon
import dev.khushal.sift.ai.AiWorker
import dev.khushal.sift.ai.RuleDrafter
import dev.khushal.sift.classify.RuleType
import dev.khushal.sift.data.AlertEntity
import dev.khushal.sift.data.BodyRow
import dev.khushal.sift.data.DefaultTags
import dev.khushal.sift.ingest.Activity
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.withContext
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.Notify
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.RuleEntity
import dev.khushal.sift.data.SenderEntity
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.data.TagEntity
import dev.khushal.sift.data.ThreadRow
import dev.khushal.sift.ingest.Pipeline
import dev.khushal.sift.ingest.Sync
import dev.khushal.sift.ingest.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Inbox : Screen
    data class Thread(val key: String, val address: String? = null) : Screen
    data object Compose : Screen
    /** [page] null is the settings menu; otherwise one of [dev.khushal.sift.ui.SettingsPage]. */
    data class Settings(val page: String? = null) : Screen
    data object AiLog : Screen
    data object AiUsage : Screen
    data object Bills : Screen
    data object Money : Screen
}

/** The top-level screens in the bottom bar, in order. */
val TABS = listOf(Screen.Inbox, Screen.Money, Screen.Bills, Screen.Settings())

/** One editable rule in the rule sheet, drafted by the AI or written by hand. */
data class DraftRule(val id: Int, val type: Int, val pattern: String, val tag: String)

sealed interface SheetState {
    /** Re-tag one message ([message] set) or a whole sender ([message] null). */
    data class Retag(val threadKey: String, val senderName: String, val message: MessageEntity?, val currentTagId: Long?) : SheetState
    data object NewTag : SheetState
    data object NewRule : SheetState
    data object ApiKey : SheetState
    data class EditTag(val tag: TagEntity) : SheetState
    data class ThreadActions(val row: ThreadRow, val name: String) : SheetState
    data object Theme : SheetState
    /** A settings page shown as a tall drawer; see [dev.khushal.sift.ui.SettingsPage]. */
    data class Page(val page: String) : SheetState
    data object Activity : SheetState
    data class BillActions(val alert: AlertEntity) : SheetState
    data class TxnActions(val txn: dev.khushal.sift.data.TxnEntity, val sender: String) : SheetState
}

/** Pseudo-tab id for archived conversations. */
const val ARCHIVED = -1L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val dao = SiftDb.get(ctx).dao()
    val prefs = Prefs(ctx)

    var hasPermission by mutableStateOf(Sync.hasSmsPermission(ctx))
        private set
    val importState = Sync.state

    val stack = mutableStateListOf<Screen>(Screen.Inbox)
    var sheet by mutableStateOf<SheetState?>(null)

    /** The drawer a sheet was opened from, so closing it returns there (e.g. Tags → Edit tag → Tags). */
    private var sheetParent: SheetState? = null

    fun pushSheet(s: SheetState) { sheetParent = sheet; sheet = s }

    fun closeSheet() { sheet = sheetParent; sheetParent = null }

    // Swipe actions (Settings → Swipe actions)
    var swipeRight by mutableStateOf(prefs.swipeRight)
        private set
    var swipeLeft by mutableStateOf(prefs.swipeLeft)
        private set
    fun chooseSwipeRight(k: String) { swipeRight = k; prefs.swipeRight = k }
    fun chooseSwipeLeft(k: String) { swipeLeft = k; prefs.swipeLeft = k }

    /** Swipe action "Spam": everything from this sender goes to Spam, with Undo. */
    fun markSpam(row: ThreadRow, name: String) {
        io {
            val spam = DefaultTags.builtinIds(dao.tags()).spam
            val before = dao.sender(row.threadKey)
            val s = before ?: SenderEntity(row.threadKey, name, false)
            dao.upsertSender(s.copy(userTagId = spam))
            dao.applyLearned(row.threadKey, spam)
            offerUndo("Moved $name to Spam") {
                dao.upsertSender(s.copy(userTagId = before?.userTagId))
                Pipeline.reclassifyAll(ctx)
            }
        }
    }

    /** Selected tab: null is the smart Inbox (tags marked "show in inbox"). */
    val tab = MutableStateFlow<Long?>(null)
    val query = MutableStateFlow("")

    var themeKey by mutableStateOf(prefs.theme)
        private set
    var appearance by mutableStateOf(runCatching { Appearance.valueOf(prefs.appearance.uppercase()) }.getOrDefault(Appearance.SYSTEM))
        private set
    var themedIcon by mutableStateOf(prefs.themedIcon)
        private set

    fun chooseTheme(key: String) {
        themeKey = key
        prefs.theme = key
        // The launcher icon switches when you leave the app (MainActivity.onStop): Android closes
        // the screen if the alias it was opened through is disabled while it's showing.
    }

    fun chooseAppearance(a: Appearance) {
        appearance = a
        prefs.appearance = a.name.lowercase()
    }

    fun chooseThemedIcon(on: Boolean) {
        themedIcon = on
        prefs.themedIcon = on
    }

    var logosEnabled by mutableStateOf(prefs.logosEnabled)
        private set

    fun chooseLogos(on: Boolean) {
        logosEnabled = on
        prefs.logosEnabled = on
        io { if (on) dev.khushal.sift.ingest.Logos.resolveDomains(ctx) else dev.khushal.sift.ingest.Logos.clear(ctx) }
    }


    var crashReports by mutableStateOf(prefs.crashReports)
        private set

    /** Takes effect on the next app start, when Sentry is (or isn't) initialised. */
    fun chooseCrashReports(on: Boolean) {
        crashReports = on
        prefs.crashReports = on
        if (!on) io.sentry.Sentry.close()
    }

    var aiEnabled by mutableStateOf(prefs.aiEnabled)
        private set
    var aiModel by mutableStateOf(prefs.aiModel)
        private set
    // Filled in off the main thread at startup: reading them means a Keystore decrypt.
    var hasApiKey by mutableStateOf(false)
        private set

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    /** For flows that do real work (grouping, parsing, sums): keep it off the main thread. */
    private fun <T> Flow<T>.heavy(initial: T): StateFlow<T> = flowOn(Dispatchers.Default).state(initial)

    /** Background jobs for the activity bar, including AI work that's queued but not running yet. */
    val activity: StateFlow<List<Activity.Task>> = combine(
        Activity.tasks,
        WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow("ai"),
        WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow("import"),
    ) { tasks, ai, import ->
        // Work that's queued but not running (stopped by Android, waiting for network, retrying)
        // still shows, so a pause never looks like it silently stopped.
        fun waiting(infos: List<WorkInfo>, id: String, what: String): Activity.Task? {
            val w = infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED } ?: return null
            if (tasks.any { it.id == id }) return null
            val why = when {
                w.runAttemptCount > 0 -> "paused · resumes on its own"
                w.constraints.requiredNetworkType != androidx.work.NetworkType.NOT_REQUIRED -> "waiting for network"
                else -> "starting"
            }
            return Activity.Task(id, "$what · $why")
        }
        tasks + listOfNotNull(waiting(ai, Activity.AI, "AI sorting"), waiting(import, Activity.IMPORT, "Sorting messages"))
    }.state(emptyList())

    /** A live one-time code shown at the top of the inbox until it expires or you remove it. */
    data class LiveOtp(val message: MessageEntity, val code: String, val expiresAt: Long)

    private val dismissed = MutableStateFlow(prefs.dismissedOtps)

    val liveOtps: StateFlow<List<LiveOtp>> = combine(
        dao.recentOtps(System.currentTimeMillis() - 86_400_000L), dismissed, dev.khushal.sift.notify.OtpEvents.version,
    ) { msgs, gone, _ ->
        val removed = gone + prefs.dismissedOtps
        msgs.filter { it.id !in removed }
            .map { LiveOtp(it, it.otp!!, dev.khushal.sift.classify.OtpExpiry.expiresAt(it.body, it.date)) }
    }.heavy(emptyList())

    fun copyOtp(o: LiveOtp) = dev.khushal.sift.ui.copyOtp(ctx, o.code)

    fun dismissOtp(o: LiveOtp) {
        val next = dismissed.value + o.message.id
        dismissed.value = next
        prefs.dismissedOtps = next
        dev.khushal.sift.notify.Notifier.cancelOtp(ctx, o.message.id)
    }

    /** Why the last AI run stopped early, if it did; shown under "Sort undecided now". */
    val aiError: StateFlow<String?> = Activity.tasks.map { prefs.aiLastError }.state(prefs.aiLastError)

    // Money
    val month = MutableStateFlow(YearMonth.now())
    var moneyOverview by mutableStateOf(true)
    val money: StateFlow<MoneySummary?> = month.flatMapLatest { m ->
        combine(dao.txnsBetween(m.startMs(), m.endMs()), dao.txnsBetween(m.minusMonths(1).startMs(), m.startMs()), dao.sendersFlow()) { cur, prev, senders ->
            Insights.money(m, cur, prev, senders.associate { it.threadKey to it.displayName })
        }
    }.heavy(null)
    val firstTxnMonth: StateFlow<YearMonth?> = dao.firstTxnDate().map { it?.let { ms -> YearMonth.from(ms.localDate()) } }.state(null)

    // Bills
    private val today get() = LocalDate.now().toEpochDay()
    // Overdue bills linger for three days, then drop off Upcoming.
    val upcoming: StateFlow<List<AlertEntity>> = dao.upcomingAlerts(today - 3).state(emptyList())
    val allBills: StateFlow<List<AlertEntity>> = dao.recentAlerts(today - 60).state(emptyList())

    // AI usage and the sent log
    val usage: StateFlow<Insights.Usage?> = dao.callsSince(System.currentTimeMillis() - 31L * 86_400_000).map {
        Insights.usage(it, YearMonth.now().startMs(), LocalDate.now())
    }.heavy(null)
    val sent: StateFlow<Insights.SentSummary?> = combine(dao.logAllFlow(), dao.tagsFlow()) { log, tags ->
        Insights.sent(log, tags.associate { AiWorker.tagKey(it.name, it.builtin) to it.name })
    }.heavy(null)
    val pendingBills = dao.billQueueCount().state(0)

    val tags: StateFlow<List<TagEntity>> = dao.tagsFlow().state(emptyList())
    val senders: StateFlow<Map<String, SenderEntity>> = dao.sendersFlow().map { l -> l.associateBy { it.threadKey } }.state(emptyMap())
    val unreadByTag: StateFlow<Map<Long?, Int>> = dao.unreadByTagFlow().map { l -> l.associate { it.tagId to it.count } }.state(emptyMap())
    val rules = dao.rulesFlow().state(emptyList())
    val aiLog = dao.logFlow().state(emptyList())
    val pendingAi = dao.pendingAiCount().state(0)
    val messageCount = dao.messageCount().state(0)

    private val archivedAt: Flow<Map<String, Long>> =
        dao.sendersFlow().map { l -> l.filter { it.archivedAt > 0 }.associate { it.threadKey to it.archivedAt } }

    private fun ThreadRow.archived(at: Map<String, Long>) = (at[threadKey] ?: 0) >= lastDate

    val threads: StateFlow<List<ThreadRow>> = tab.flatMapLatest { t ->
        when (t) {
            null -> combine(dao.threadsFlow(), dao.tagsFlow(), archivedAt) { rows, tags, at ->
                val hidden = tags.filter { !it.showInInbox }.map { it.id }.toSet()
                rows.filter { (it.tagId == null || it.tagId !in hidden) && !it.archived(at) }
            }
            ARCHIVED -> combine(dao.threadsFlow(), archivedAt) { rows, at -> rows.filter { it.archived(at) } }
            else -> combine(dao.threadsByTagFlow(t), archivedAt) { rows, at -> rows.filter { !it.archived(at) } }
        }
    }.heavy(emptyList())

    val archivedCount: StateFlow<Int> = combine(dao.threadsFlow(), archivedAt) { rows, at -> rows.count { it.archived(at) } }.heavy(0)

    /** The last swipe or quick action, offered back as Undo for a few seconds. */
    data class Undo(val label: String, val revert: suspend () -> Unit)
    var undo by mutableStateOf<Undo?>(null)
        private set
    private var undoJob: kotlinx.coroutines.Job? = null

    private fun offerUndo(label: String, revert: suspend () -> Unit) {
        undoJob?.cancel()
        undo = Undo(label, revert)
        undoJob = viewModelScope.launch { kotlinx.coroutines.delay(4_000); undo = null }
    }

    fun runUndo() {
        val u = undo ?: return
        undo = null
        undoJob?.cancel()
        io { u.revert() }
    }

    fun toggleRead(row: ThreadRow) = io {
        if (row.unread > 0) dao.markThreadRead(row.threadKey) else dao.markThreadUnread(row.threadKey)
    }

    fun archive(row: ThreadRow, name: String) {
        io { dao.setArchived(row.threadKey, System.currentTimeMillis()) }
        offerUndo("Archived $name") { dao.setArchived(row.threadKey, 0) }
    }

    fun unarchive(row: ThreadRow, name: String) {
        io { dao.setArchived(row.threadKey, 0) }
        offerUndo("Moved $name back") { dao.setArchived(row.threadKey, System.currentTimeMillis()) }
    }

    val searchResults: StateFlow<List<MessageEntity>> = query.debounce(150).flatMapLatest { q ->
        if (q.isBlank()) flowOf(emptyList()) else dao.searchFlow(q.trim())
    }.state(emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            hasApiKey = !prefs.apiKey.isNullOrBlank()
            DefaultTags.seed(dao)
        }
    }

    fun thread(key: String) = dao.threadFlow(key)

    // Navigation
    fun open(screen: Screen) {
        sheet = null; sheetParent = null
        stack.add(screen)
    }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
    /** Bottom-bar navigation: every tab sits one step above the inbox, so back always lands there. */
    fun selectTab(screen: Screen) {
        sheet = null; sheetParent = null
        if (stack.size == (if (screen == Screen.Inbox) 1 else 2) && stack.last() == screen) return
        stack.clear()
        stack.add(Screen.Inbox)
        if (screen != Screen.Inbox) stack.add(screen)
    }

    fun openBills() {
        stack.clear()
        stack.add(Screen.Inbox)
        stack.add(Screen.Bills)
    }

    fun openThreadFromNotification(key: String) {
        stack.clear()
        stack.add(Screen.Inbox)
        stack.add(Screen.Thread(key))
    }

    fun onPermissionsResult() {
        hasPermission = Sync.hasSmsPermission(ctx)
        if (hasPermission) {
            (ctx as? SiftApp ?: getApplication<SiftApp>()).startWatching()
            syncNow()
        }
    }

    fun syncNow(full: Boolean = false) = Sync.start(ctx, full)

    fun markRead(threadKey: String) = io { dao.markThreadRead(threadKey) }

    /** Debug builds only: two fake background jobs, to check the activity ring and sheet. */
    fun demoActivity() = io {
        for (i in 0..40) {
            Activity.update("demo1", "Sorting older messages", i * 25, 1000)
            Activity.update("demo2", "Sorting with AI", i, 40)
            kotlinx.coroutines.delay(200)
        }
        Activity.end("demo1"); Activity.end("demo2")
    }

    // Sending
    var sendHint by mutableStateOf<String?>(null)
        private set

    fun canSend() = dev.khushal.sift.ingest.Outbox.canSend(ctx)

    fun onSendPermission(granted: Boolean) {
        sendHint = if (granted) null else "Allow Sift to send SMS in App info (⋮ → Allow restricted settings if it's greyed out)."
    }

    fun send(address: String, text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        sendHint = null
        io {
            dev.khushal.sift.ingest.Outbox.send(ctx, address, body)
            // A conversation you write in isn't archived any more.
            dao.setArchived(dev.khushal.sift.classify.Senders.threadKey(address), 0)
        }
    }

    fun retrySend(m: MessageEntity) = io { dev.khushal.sift.ingest.Outbox.retry(ctx, m) }

    /** Opens (or starts) the conversation with [address] from the new-message screen. */
    fun startConversation(address: String) {
        val key = dev.khushal.sift.classify.Senders.threadKey(address)
        stack.removeAll { it is Screen.Compose }
        stack.add(Screen.Thread(key, address))
    }

    suspend fun searchContacts(q: String) = dev.khushal.sift.ingest.Contacts.search(ctx, q)

    fun markAllRead() = io {
        val t = tab.value
        if (t == null) dao.markInboxRead() else dao.markTagRead(t)
    }

    fun setBill(alert: AlertEntity, status: Int) = io { dao.setAlertStatus(alert.id, status) }

    /** "Not a bill": dismiss it, and optionally stop finding bills in this sender's messages. */
    fun notABill(alert: AlertEntity, wholeSender: Boolean) {
        io {
            dao.setAlertStatus(alert.id, dev.khushal.sift.data.AlertStatus.DISMISSED)
            if (wholeSender) { dao.setNoBills(alert.threadKey, true); dao.dismissAlertsFor(alert.threadKey) }
        }
        offerUndo(if (wholeSender) "No more bills from ${alert.biller}" else "Removed bill") {
            dao.setAlertStatus(alert.id, dev.khushal.sift.data.AlertStatus.OPEN)
            if (wholeSender) dao.setNoBills(alert.threadKey, false)
        }
    }

    /** "Not a transaction": drop it from the money view, optionally for the whole sender. */
    fun notATxn(txn: dev.khushal.sift.data.TxnEntity, wholeSender: Boolean, senderName: String) {
        io {
            if (wholeSender) { dao.setNoTxns(txn.threadKey, true); dao.deleteTxnsFor(txn.threadKey) } else dao.deleteTxn(txn.messageId)
        }
        offerUndo(if (wholeSender) "Ignoring transactions from $senderName" else "Removed transaction") {
            if (wholeSender) dao.setNoTxns(txn.threadKey, false)
            // Re-reads the message(s) to put the transaction back.
            val tags = DefaultTags.builtinIds(dao.tags())
            val msgs = if (wholeSender) dao.threadMessages(txn.threadKey) else listOfNotNull(dao.message(txn.messageId))
            msgs.forEach { dev.khushal.sift.ingest.Extract.onMessage(dao, it, tags, senderName) }
        }
    }

    fun shiftMonth(by: Long) {
        val next = month.value.plusMonths(by)
        if (!next.isAfter(YearMonth.now())) month.value = next
    }

    // Rule drafting
    val drafts = mutableStateListOf<DraftRule>()
    var draftNote by mutableStateOf<String?>(null)
        private set
    var drafting by mutableStateOf(false)
        private set
    var draftError by mutableStateOf<String?>(null)
        private set
    private var nextDraftId = 0
    private var bodies: List<BodyRow>? = null

    fun startRuleSheet() {
        drafts.clear(); draftNote = null; draftError = null
        if (!(aiEnabled && hasApiKey)) addBlankDraft()
        pushSheet(SheetState.NewRule)
        io { bodies = dao.allBodies() }
    }

    fun addBlankDraft() {
        drafts += DraftRule(nextDraftId++, RuleType.SENDER, "", tags.value.firstOrNull { it.builtin == "updates" }?.name ?: "")
    }

    fun updateDraft(d: DraftRule) {
        val i = drafts.indexOfFirst { it.id == d.id }
        if (i >= 0) drafts[i] = d
    }

    fun draftRules(request: String) {
        if (request.isBlank() || drafting) return
        drafting = true; draftError = null
        viewModelScope.launch {
            RuleDrafter.draft(ctx, request.trim())
                .onSuccess { r ->
                    drafts.clear()
                    r.rules.forEach { drafts += DraftRule(nextDraftId++, it.type, it.pattern, it.tag) }
                    draftNote = r.note
                }
                .onFailure { draftError = it.message ?: "Something went wrong." }
            drafting = false
        }
    }

    fun releaseBodies() { bodies = null }

    /** How many stored messages a draft rule would catch, so you can check it before saving. */
    suspend fun countMatches(type: Int, pattern: String): Int? = withContext(Dispatchers.Default) {
        val all = bodies ?: return@withContext null
        val p = pattern.trim()
        if (p.isEmpty()) return@withContext 0
        val re = runCatching { if (type == RuleType.REGEX) Regex(p, RegexOption.IGNORE_CASE) else Regex(Regex.escape(p), RegexOption.IGNORE_CASE) }
            .getOrNull() ?: return@withContext null
        all.count { re.containsMatchIn(if (type == RuleType.SENDER) it.address else it.body) }
    }

    fun saveDrafts() {
        val valid = drafts.filter { it.pattern.isNotBlank() && it.tag.isNotBlank() }
        if (valid.isEmpty()) return
        sheet = null
        io {
            Activity.track(Activity.RESORT, "Applying rules") {
                val byName = dao.tags().associateBy { it.name.lowercase() }.toMutableMap()
                for (d in valid) {
                    val tag = byName[d.tag.trim().lowercase()] ?: run {
                        val pos = (byName.values.maxOfOrNull { it.position } ?: 0) + 1
                        val color = DefaultTags.freeColor(byName.values.toList())
                        val id = dao.insertTag(TagEntity(name = d.tag.trim(), color = color, notify = Notify.SILENT, showInInbox = true, builtin = null, position = pos))
                        TagEntity(id = id, name = d.tag.trim(), color = color, notify = Notify.SILENT, showInInbox = true, builtin = null, position = pos)
                            .also { byName[it.name.lowercase()] = it }
                    }
                    dao.insertRule(RuleEntity(type = d.type, pattern = d.pattern.trim(), tagId = tag.id))
                }
                Pipeline.reclassifyAll(ctx)
            }
        }
    }

    // Tagging
    fun retag(state: SheetState.Retag, tagId: Long, applyToSender: Boolean) = io {
        state.message?.let { dao.setUserTag(it.id, tagId) }
        if (applyToSender || state.message == null) {
            val s = dao.sender(state.threadKey) ?: SenderEntity(state.threadKey, state.senderName, false)
            dao.upsertSender(s.copy(userTagId = tagId))
            dao.applyLearned(state.threadKey, tagId)
        }
    }

    fun setTagNotify(tag: TagEntity) = io {
        val next = when (tag.notify) { Notify.LOUD -> Notify.SILENT; Notify.SILENT -> Notify.OFF; else -> Notify.LOUD }
        dao.updateTag(tag.copy(notify = next))
    }

    fun setTagInbox(tag: TagEntity, show: Boolean) = io { dao.updateTag(tag.copy(showInInbox = show)) }

    fun addTag(name: String, color: Long) = io {
        val n = name.trim()
        if (n.isEmpty()) return@io
        val pos = (tags.value.maxOfOrNull { it.position } ?: 0) + 1
        dao.insertTag(TagEntity(name = n, color = color, notify = Notify.SILENT, showInInbox = true, builtin = null, position = pos))
    }

    fun updateTag(tag: TagEntity) = io { dao.updateTag(tag) }

    fun deleteTag(tag: TagEntity) = io {
        if (tag.builtin != null) return@io
        if (tab.value == tag.id) tab.value = null
        val personal = DefaultTags.builtinIds(dao.tags()).personal
        dao.deleteRulesFor(tag.id)
        dao.forgetSenderTag(tag.id)
        dao.moveTag(tag.id, personal)
        dao.deleteCustomTag(tag.id)
        Pipeline.reclassifyAll(ctx)
    }

    fun addRule(type: Int, pattern: String, tagId: Long) = io {
        if (pattern.isBlank()) return@io
        dao.insertRule(RuleEntity(type = type, pattern = pattern.trim(), tagId = tagId))
        Pipeline.reclassifyAll(ctx)
    }

    fun deleteRule(rule: RuleEntity) = io {
        dao.deleteRule(rule.id)
        Pipeline.reclassifyAll(ctx)
    }

    fun reclassify() = io { Activity.track(Activity.RESORT, "Re-sorting messages") { Pipeline.reclassifyAll(ctx) } }

    // AI
    fun setAi(enabled: Boolean) {
        prefs.aiEnabled = enabled
        aiEnabled = enabled
        // Turning AI on sorts the whole backlog, not just the newest few.
        if (enabled && hasApiKey) classifyBacklog()
    }

    fun setApiKey(key: String) {
        prefs.apiKey = key
        hasApiKey = !prefs.apiKey.isNullOrBlank()
        if (hasApiKey && !aiEnabled) setAi(true)
    }

    fun setModel(model: String) {
        prefs.aiModel = model
        aiModel = prefs.aiModel
    }

    var aiTest by mutableStateOf<String?>(null)
        private set
    var aiTesting by mutableStateOf(false)
        private set

    /** Sends a one-line request with [key] (or the saved key) and [model], and reports how it went. */
    fun testAi(key: String, model: String) {
        val k = key.trim().ifEmpty { prefs.apiKey.orEmpty() }
        if (k.isEmpty()) { aiTest = "Paste a key first."; return }
        aiTesting = true; aiTest = null
        viewModelScope.launch(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            aiTest = try {
                val reply = AiClient(k, model.trim().ifEmpty { Prefs.DEFAULT_MODEL }).completePrompt("Reply with JSON only: {\"ok\":true}")
                val ms = System.currentTimeMillis() - start
                if ("ok" in reply.content) "Works · %.1f s".format(ms / 1000.0) else "Answered, but not in the expected format. Try another model."
            } catch (e: Exception) {
                if (e is AiClient.ModelUnavailable) "This model isn't available on your account. Try ${Prefs.DEFAULT_MODEL.substringAfter('/')}."
                else AiClient.explain(e)
            }
            aiTesting = false
        }
    }

    fun clearAiTest() { aiTest = null }

    fun classifyBacklog() {
        // Show it in the activity bar straight away; the worker takes over once it starts.
        Activity.update(Activity.AI, "Sorting with AI", 0, pendingAi.value)
        Work.runAi(ctx, expedited = false, limit = 300)
    }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }


}
