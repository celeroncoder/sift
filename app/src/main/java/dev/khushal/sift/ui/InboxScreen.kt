package dev.khushal.sift.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.khushal.sift.ARCHIVED
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.SheetState
import dev.khushal.sift.Screen
import dev.khushal.sift.classify.BillKind
import dev.khushal.sift.data.AlertEntity
import dev.khushal.sift.data.AlertStatus
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.TagEntity
import dev.khushal.sift.data.ThreadRow
import dev.khushal.sift.notify.BillReminders
import java.time.LocalDate

@Composable
fun InboxScreen(vm: AppViewModel) {
    val c = Sift.colors
    val tags by vm.tags.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val threads by vm.threads.collectAsStateWithLifecycle()
    val unread by vm.unreadByTag.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    val tagsById = remember(tags) { tags.associateBy { it.id } }
    val inboxUnread = unread.entries.sumOf { (id, n) -> if (id == null || tagsById[id]?.showInInbox != false) n else 0 }
    val tabUnread = if (tab == null) inboxUnread else unread[tab] ?: 0
    val transactionsTab = tab != null && tagsById[tab]?.builtin == "transactions"
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp + LocalActivityInset.current

    val list = rememberLazyListState()
    val archived by vm.archivedCount.collectAsStateWithLifecycle()
    // The big title eases down as soon as the list scrolls.
    val scrolled = list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 24
    val titleScale by animateFloatAsState(if (scrolled && !searching) 0.82f else 1f, tween(200), label = "title")

    Column(Modifier.fillMaxSize()) {
        TopBar {
            Row(Modifier.fillMaxWidth().padding(start = Space.gutter, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Sift", Sift.type.display, modifier = Modifier.graphicsLayer {
                        scaleX = titleScale; scaleY = titleScale; transformOrigin = TransformOrigin(0f, 0.5f)
                    }.then(if (dev.khushal.sift.BuildConfig.DEBUG) Modifier.press(onLongClick = vm::demoActivity, ripple = false) {} else Modifier))
                    T(if (inboxUnread > 0) "%,d unread in your inbox".format(inboxUnread) else "All caught up", Sift.type.caption, c.muted, maxLines = 1)
                }
                ActivityButton(vm)
                IconButton(if (searching) Icons.Close else Icons.Search, {
                    searching = !searching
                    if (!searching) vm.query.value = ""
                })
                Spacer(Modifier.width(8.dp))
                IconButton(Icons.Sliders, { vm.open(Screen.Settings()) })
            }

            AnimatedVisibility(searching, enter = expandVertically(tween(220)) + fadeIn(), exit = shrinkVertically(tween(180)) + fadeOut()) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Field(
                    query, { vm.query.value = it }, "Search messages and senders",
                    Modifier.padding(horizontal = Space.gutter, vertical = 8.dp).focusRequester(focus),
                    leading = Icons.Search,
                )
            }

            if (!(searching && query.isNotBlank())) {
                val chips = rememberLazyListState()
                LazyRow(
                    state = chips,
                    modifier = Modifier.fadingEdgesX(chips),
                    contentPadding = PaddingValues(horizontal = Space.gutter, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Chip("Inbox", tab == null, { vm.tab.value = null }, count = inboxUnread) }
                    items(tags, key = { it.id }) { t ->
                        Chip(t.name, tab == t.id, { vm.tab.value = t.id }, dot = Color(t.color), count = unread[t.id] ?: 0)
                    }
                    if (archived > 0 || tab == ARCHIVED) item {
                        Chip("Archived", tab == ARCHIVED, { vm.tab.value = ARCHIVED }, dot = c.faint)
                    }
                }
            }
            if (transactionsTab && !searching) {
                Box(Modifier.padding(start = Space.gutter, end = Space.gutter, bottom = 8.dp)) {
                    Segmented(listOf("Overview", "Messages"), if (vm.moneyOverview) 0 else 1) { vm.moneyOverview = it == 0 }
                }
            }
            ActivityLine(vm)
        }

        if (searching && query.isNotBlank()) {
            SearchResults(vm, results, senders.mapValues { it.value.displayName }, tagsById, bottom)
            return@Column
        }

        if (transactionsTab && vm.moneyOverview) {
            MoneyView(vm, bottom)
            return@Column
        }

        val showBills = tab == null && upcoming.isNotEmpty()
        val otps by vm.liveOtps.collectAsStateWithLifecycle()
        val showOtps = (tab == null || tagsById[tab]?.builtin == "otp") && otps.isNotEmpty()
        // The list keeps the first conversation anchored when the bills card is inserted above it;
        // if you're at the top, follow the card instead so it doesn't end up hidden.
        LaunchedEffect(showBills) {
            if (showBills && list.firstVisibleItemIndex <= 1) list.scrollToItem(0)
        }
        if (threads.isEmpty() && !showBills && !showOtps) {
            EmptyState(tab?.let { tagsById[it] }, archivedTab = tab == ARCHIVED)
        } else {
            LazyColumn(Modifier.fillMaxSize().fadingEdges(list), state = list, contentPadding = PaddingValues(top = 10.dp, bottom = bottom)) {
                if (showOtps) {
                    item(key = "otps") { Box(Modifier.animateItem()) { LiveCodes(vm, otps, senders) } }
                }
                if (showBills) {
                    item(key = "bills") { Box(Modifier.animateItem()) { UpcomingBills(vm, upcoming) } }
                }
                if (tab == null && threads.isNotEmpty()) {
                    item(key = "conversations") {
                        Row(Modifier.padding(start = Space.gutter, end = Space.gutter, top = if (showBills) 4.dp else 8.dp).animateItem(), verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Conversations", Modifier.weight(1f), bottom = 0.dp)
                            if (inboxUnread > 0) {
                                Row(
                                    Modifier.heightIn(min = Space.touch).press(shape = CircleShape, onClick = vm::markAllRead).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.CheckCheck, c.muted, 13.dp)
                                    Spacer(Modifier.width(4.dp))
                                    T("Mark all read", Sift.type.caption, c.muted)
                                }
                            }
                        }
                    }
                }
                items(threads, key = { it.threadKey }) { row ->
                    val name = senders[row.threadKey]?.displayName ?: row.address
                    Box(Modifier.animateItem()) {
                        // Actions come from Settings → Swipe actions.
                        fun action(key: String): SwipeAction? = when (key) {
                            "read" -> SwipeAction(
                                if (row.unread > 0) Icons.CheckCheck else Icons.MailOpen,
                                if (row.unread > 0) "Read" else "Unread", c.accent, dismisses = false,
                            ) { vm.toggleRead(row) }
                            "archive" -> SwipeAction(Icons.Archive, "Archive", c.accent2, dismisses = true) { vm.archive(row, name) }
                            "spam" -> SwipeAction(Icons.Ban, "Spam", c.danger, dismisses = true) { vm.markSpam(row, name) }
                            else -> null
                        }
                        SwipeRow(
                            start = action(vm.swipeRight),
                            end = if (tab == ARCHIVED) SwipeAction(Icons.Inbox, "Inbox", c.accent2, dismisses = true) { vm.unarchive(row, name) }
                            else action(vm.swipeLeft),
                        ) {
                            ThreadItem(
                                row = row,
                                name = name,
                                domain = senders[row.threadKey]?.domain,
                                tag = row.tagId?.let(tagsById::get),
                                showTag = tab == null || tab == ARCHIVED,
                                onClick = { vm.open(Screen.Thread(row.threadKey)) },
                                onLongClick = { vm.sheet = SheetState.ThreadActions(row, name) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One-time codes that still work, newest first, each with a live countdown. They drop off at
 * expiry (the list re-checks every second while any are showing) or when you tap ✕.
 */
@Composable
private fun LiveCodes(vm: AppViewModel, otps: List<AppViewModel.LiveOtp>, senders: Map<String, dev.khushal.sift.data.SenderEntity>) {
    val c = Sift.colors
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(otps) {
        while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1_000) }
    }
    val live = otps.filter { it.expiresAt > now }
    if (live.isEmpty()) return
    Column(Modifier.padding(horizontal = Space.gutter).padding(top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.heightIn(min = Space.touch), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Codes · ${live.size}", Modifier.weight(1f), bottom = 0.dp)
        }
        Group {
            live.forEachIndexed { i, o ->
                if (i > 0) Hairline(68.dp)
                val sender = senders[o.message.threadKey]
                var copied by remember(o.message.id) { mutableStateOf(false) }
                LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1_600); copied = false } }
                Row(
                    Modifier.fillMaxWidth().press(scale = 0.99f) { vm.open(Screen.Thread(o.message.threadKey)) }
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SenderAvatar(sender?.displayName ?: o.message.address, c.muted, o.message.address, sender?.domain, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(dev.khushal.sift.classify.Signals.groupCode(o.code), Sift.type.mono.copy(fontSize = Sift.type.heading.fontSize), maxLines = 1)
                        val secs = ((o.expiresAt - now) / 1000).coerceAtLeast(0)
                        T(
                            "${sender?.displayName ?: o.message.address} · expires in " + if (secs >= 60) "${secs / 60}:${"%02d".format(secs % 60)}" else "${secs}s",
                            Sift.type.caption, if (secs < 60) c.danger else c.muted, maxLines = 1,
                        )
                    }
                    Box(
                        Modifier.press(shape = CircleShape) { vm.copyOtp(o); copied = true }.heightIn(min = Space.touch).clip(CircleShape).background(glass(selected = true)).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (copied) Icons.Check else Icons.Copy, c.text, 16.dp)
                            Spacer(Modifier.width(6.dp))
                            T(if (copied) "Copied" else "Copy", Sift.type.label)
                        }
                    }
                    IconButton(Icons.Close, { vm.dismissOtp(o) }, filled = false, tint = c.faint)
                }
            }
        }
    }
}

/** "Due in 3 days", "Due today", "2 days overdue". */
fun dueLabel(dueDay: Long): String {
    val days = dueDay - LocalDate.now().toEpochDay()
    return when {
        days == 0L -> "Due today"
        days == 1L -> "Due tomorrow"
        days > 1 -> "Due in $days days"
        days == -1L -> "1 day overdue"
        else -> "${-days} days overdue"
    }
}

@Composable
private fun UpcomingBills(vm: AppViewModel, bills: List<AlertEntity>) {
    val c = Sift.colors
    val senders by vm.senders.collectAsStateWithLifecycle()
    Column(Modifier.padding(horizontal = Space.gutter).padding(top = 4.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Upcoming · ${bills.size}", Modifier.weight(1f), bottom = 0.dp)
            Box(Modifier.heightIn(min = Space.touch).press(shape = CircleShape) { vm.open(Screen.Bills) }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                T("See all", Sift.type.caption, c.muted)
            }
        }
        Group {
            bills.take(3).forEachIndexed { i, a ->
                if (i > 0) Hairline(64.dp)
                BillRow(
                    a, onOpen = { vm.open(Screen.Thread(a.threadKey)) }, onPaid = { vm.setBill(a, AlertStatus.DONE) },
                    onLongClick = { vm.sheet = SheetState.BillActions(a) },
                    domain = senders[a.threadKey]?.domain,
                )
            }
        }
    }
}

@Composable
fun BillRow(a: AlertEntity, onOpen: () -> Unit, onPaid: (() -> Unit)?, onLongClick: (() -> Unit)? = null, domain: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = Sift.colors
    val days = a.dueDay - LocalDate.now().toEpochDay()
    val urgent = a.status == AlertStatus.OPEN && days <= 1
    Row(
        Modifier.fillMaxWidth().press(scale = 0.99f, onLongClick = onLongClick, onClick = onOpen).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The company's logo when known, with a small badge for the kind of bill.
        Box(Modifier.size(40.dp)) {
            if (!domain.isNullOrBlank()) SenderAvatar(a.biller, c.muted, a.threadKey.substringAfter(':'), domain, 38.dp)
            else Box(
                Modifier.size(40.dp).clip(CircleShape).background(glass()),
                contentAlignment = Alignment.Center,
            ) { Icon(if (a.kind == BillKind.CARD) Icons.Wallet else Icons.Calendar, c.muted, 18.dp) }
            if (urgent) Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(c.surface).padding(2.dp).clip(CircleShape).background(c.danger))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(a.biller, Sift.type.label, maxLines = 1)
            T(
                BillKind.label(a.kind) + " · " + if (a.status == AlertStatus.OPEN) dueLabel(a.dueDay) else if (a.status == AlertStatus.DONE) "Paid" else "Dismissed",
                Sift.type.caption, if (urgent) c.danger else c.muted, maxLines = 1,
            )
        }
        a.amount?.let {
            Spacer(Modifier.width(12.dp))
            T(BillReminders.rupees(it), Sift.type.bodyStrong, if (a.status == AlertStatus.OPEN) c.text else c.muted)
        }
        if (onPaid != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.press(shape = CircleShape, onClick = onPaid).clip(CircleShape).background(glass()).padding(horizontal = 12.dp, vertical = 8.dp),
            ) { T("Paid", Sift.type.caption) }
        }
        trailing?.invoke()
    }
}

/**
 * One conversation. Unread = an accent dot in the left margin (no count badge). The tag shows as a
 * small coloured dot beside the time; the filter chips carry the same colours as the legend.
 */
@Composable
private fun ThreadItem(row: ThreadRow, name: String, domain: String?, tag: TagEntity?, showTag: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = Sift.colors
    val unread = row.unread > 0
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier.fillMaxWidth().press(scale = 0.985f, onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() }, onClick = onClick),
    ) {
        AnimatedVisibility(
            unread, modifier = Modifier.padding(start = 8.dp, top = Space.rowV + 20.dp),
            enter = scaleIn(spring(Spring.DampingRatioMediumBouncy)) + fadeIn(), exit = scaleOut(tween(120)) + fadeOut(tween(120)),
        ) { Dot(c.accent, 8.dp) }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.rowV), verticalAlignment = Alignment.Top) {
            SenderAvatar(name, c.muted, row.address, domain)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(name, Sift.type.heading, c.text, Modifier.weight(1f), maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    if (showTag && tag != null) {
                        Dot(Color(tag.color), 6.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    T(shortTime(row.lastDate), Sift.type.caption, if (unread) c.muted else c.faint)
                }
                Spacer(Modifier.height(2.dp))
                T(row.snippet.replace('\n', ' '), Sift.type.body, if (unread) c.text.copy(alpha = 0.85f) else c.muted, maxLines = 2)
            }
        }
    }
}

@Composable
private fun SearchResults(
    vm: AppViewModel,
    results: List<MessageEntity>,
    names: Map<String, String>,
    tags: Map<Long, TagEntity>,
    bottom: androidx.compose.ui.unit.Dp,
) {
    val c = Sift.colors
    if (results.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { T("No matches", Sift.type.body, c.muted) }
        return
    }
    val list = rememberLazyListState()
    LazyColumn(Modifier.fadingEdges(list), state = list, contentPadding = PaddingValues(bottom = bottom)) {
        items(results, key = { it.id }) { m ->
            val tag = m.tagId?.let(tags::get)
            Column(
                Modifier.fillMaxWidth().press(scale = 0.985f) { vm.open(Screen.Thread(m.threadKey)) }.padding(horizontal = Space.gutter, vertical = Space.rowV),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(names[m.threadKey] ?: m.address, Sift.type.label, modifier = Modifier.weight(1f), maxLines = 1)
                    if (tag != null) {
                        TagPill(tag.name, Color(tag.color))
                        Spacer(Modifier.width(8.dp))
                    }
                    T(shortTime(m.date), Sift.type.caption, c.faint)
                }
                Spacer(Modifier.height(4.dp))
                T(m.body, Sift.type.body, c.muted, maxLines = 3)
            }
        }
    }
}

@Composable
private fun EmptyState(tag: TagEntity?, archivedTab: Boolean = false) {
    val c = Sift.colors
    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(24.dp)).background(glass()),
            contentAlignment = Alignment.Center,
        ) { Icon(if (tag == null) Icons.Inbox else Icons.Tag, c.muted, 24.dp) }
        Spacer(Modifier.height(20.dp))
        T(if (archivedTab) "Nothing archived" else if (tag == null) "Nothing here" else "No ${tag.name.lowercase()} yet", Sift.type.heading)
        Spacer(Modifier.height(8.dp))
        T(
            if (archivedTab) "Swipe a conversation left to archive it. It comes back when a new message arrives."
            else if (tag == null) "New messages that matter will show up here." else "Messages tagged ${tag.name} will collect here.",
            Sift.type.caption, c.muted,
        )
    }
}
