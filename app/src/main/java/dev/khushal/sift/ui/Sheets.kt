package dev.khushal.sift.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.DraftRule
import kotlinx.coroutines.delay
import dev.khushal.sift.SheetState
import dev.khushal.sift.classify.RuleType
import dev.khushal.sift.classify.Source
import dev.khushal.sift.data.DefaultTags
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.TagEntity

/** Hosts every bottom sheet. Keeps the last state while the sheet animates out. */
@Composable
fun BoxScope.Sheets(vm: AppViewModel) {
    var last by remember { mutableStateOf<SheetState?>(null) }
    vm.sheet?.let { last = it }
    val dismiss = { vm.closeSheet() }
    Sheet(visible = vm.sheet != null, onDismiss = dismiss, tall = last is SheetState.Page) {
        when (val s = last) {
            is SheetState.Page -> SettingsDrawer(vm, s.page, dismiss)
            is SheetState.Retag -> RetagSheet(vm, s, dismiss)
            SheetState.NewTag -> NewTagSheet(vm, dismiss)
            SheetState.NewRule -> NewRuleSheet(vm, dismiss)
            SheetState.ApiKey -> ApiKeySheet(vm, dismiss)
            is SheetState.EditTag -> EditTagSheet(vm, s.tag, dismiss)
            is SheetState.ThreadActions -> ThreadActionsSheet(vm, s, dismiss)
            SheetState.Theme -> ThemeSheet(vm)
            SheetState.Activity -> ActivitySheet(vm, dismiss)
            is SheetState.BillActions -> BillActionsSheet(vm, s.alert, dismiss)
            is SheetState.TxnActions -> TxnActionsSheet(vm, s, dismiss)
            null -> {}
        }
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String? = null) {
    T(title, Sift.type.title)
    if (subtitle != null) {
        Spacer(Modifier.height(4.dp))
        T(subtitle, Sift.type.caption, Sift.colors.muted)
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun RetagSheet(vm: AppViewModel, s: SheetState.Retag, dismiss: () -> Unit) {
    val c = Sift.colors
    val tags by vm.tags.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var applyToSender by remember(s) { mutableStateOf(s.message == null) }

    SheetTitle(
        if (s.message == null) "Tag everything from ${s.senderName}" else "Tag this message",
        s.message?.let { "Currently sorted by ${Source.label(it.source)}" } ?: "Future messages from this sender will go here too",
    )
    s.message?.let { m ->
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(glass()).padding(12.dp)) {
            T(m.body, Sift.type.caption, c.muted, maxLines = 3)
        }
        Spacer(Modifier.height(16.dp))
    }
    val tagScroll = rememberScrollState()
    Column(Modifier.heightIn(max = 340.dp).fadingEdges(tagScroll).verticalScroll(tagScroll)) {
        tags.forEach { t ->
            Row(
                Modifier.fillMaxWidth().press(scale = 0.98f, shape = RoundedCornerShape(16.dp)) {
                    vm.retag(s, t.id, applyToSender)
                    dismiss()
                }.clip(RoundedCornerShape(16.dp)).background(if (t.id == s.currentTagId) c.surfaceHi else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Dot(Color(t.color), 10.dp)
                Spacer(Modifier.width(12.dp))
                T(t.name, Sift.type.label, modifier = Modifier.weight(1f))
                if (t.id == s.currentTagId) Icon(Icons.Check, c.text, 16.dp)
            }
        }
    }
    if (s.message != null) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Apply to ${s.senderName}", Sift.type.label)
                T("Re-tags past and future messages from this sender", Sift.type.caption, c.muted)
            }
            Toggle(applyToSender) { applyToSender = it }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button("Copy text", primary = false, icon = Icons.Copy, modifier = Modifier.weight(1f), onClick = {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Message", s.message.body))
                dismiss()
            })
            s.message.otp?.let { code ->
                Button("Copy $code", primary = false, modifier = Modifier.weight(1f), onClick = { copyOtp(context, code); dismiss() })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    val c = Sift.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DefaultTags.palette.forEach { col ->
            Box(
                Modifier.size(36.dp).press(scale = 0.9f, shape = CircleShape) { onSelect(col) }.clip(CircleShape)
                    .border(2.dp, if (col == selected) c.text else Color.Transparent, CircleShape).padding(4.dp)
                    .clip(CircleShape).background(Color(col)),
            )
        }
    }
}

@Composable
private fun NewTagSheet(vm: AppViewModel, dismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val existing by vm.tags.collectAsStateWithLifecycle()
    var color by remember { mutableLongStateOf(DefaultTags.freeColor(existing)) }
    SheetTitle("New tag", "e.g. Work, Deliveries, Family")
    Field(name, { name = it }, "Tag name", Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    ColorPicker(color) { color = it }
    Spacer(Modifier.height(20.dp))
    Button("Create tag", onClick = { vm.addTag(name, color); dismiss() }, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank())
}

@Composable
private fun EditTagSheet(vm: AppViewModel, tag: TagEntity, dismiss: () -> Unit) {
    var name by remember(tag.id) { mutableStateOf(tag.name) }
    var color by remember(tag.id) { mutableLongStateOf(tag.color) }
    var notify by remember(tag.id) { mutableIntStateOf(tag.notify) }
    var inbox by remember(tag.id) { mutableStateOf(tag.showInInbox) }
    SheetTitle(tag.name)
    Field(name, { name = it }, "Tag name", Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    ColorPicker(color) { color = it }
    Spacer(Modifier.height(20.dp))
    T("Notifications", Sift.type.label, Sift.colors.muted, Modifier.padding(start = 4.dp, bottom = 8.dp))
    Segmented(listOf("Loud", "Silent", "Off"), when (notify) { dev.khushal.sift.data.Notify.LOUD -> 0; dev.khushal.sift.data.Notify.SILENT -> 1; else -> 2 }) {
        notify = listOf(dev.khushal.sift.data.Notify.LOUD, dev.khushal.sift.data.Notify.SILENT, dev.khushal.sift.data.Notify.OFF)[it]
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T("Show in Inbox", Sift.type.label, modifier = Modifier.weight(1f))
        Toggle(inbox) { inbox = it }
    }
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tag.builtin == null) {
            Button("Delete", primary = false, icon = Icons.Trash, modifier = Modifier.weight(1f), onClick = { vm.deleteTag(tag); dismiss() })
        }
        Button("Save", modifier = Modifier.weight(1f), enabled = name.isNotBlank(), onClick = {
            vm.updateTag(tag.copy(name = name.trim(), color = color, notify = notify, showInInbox = inbox)); dismiss()
        })
    }
}

@Composable
private fun NewRuleSheet(vm: AppViewModel, dismiss: () -> Unit) {
    val c = Sift.colors
    val aiReady = vm.aiEnabled && vm.hasApiKey
    var request by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    // The message texts used for match counts are only kept while this sheet is open.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.releaseBodies() } }

    SheetTitle("New rule", if (aiReady) "Say what should happen. Sift drafts the rule and you check it." else "Rules run before everything else.")
    Column(Modifier.heightIn(max = 520.dp).fadingEdges(scroll).verticalScroll(scroll)) {
        if (aiReady) {
            Field(request, { request = it }, "e.g. Jio and Airtel recharge reminders go to Updates", Modifier.fillMaxWidth(), minLines = 2)
            Spacer(Modifier.height(12.dp))
            if (vm.drafts.isEmpty() && !vm.drafting) {
                listOf(
                    "Zerodha, Groww and stock alerts go to a new tag Investments",
                    "Delivery and shipping updates go to Updates",
                    "Messages about loans or credit card offers are Spam",
                ).forEach { ex ->
                    T("“$ex”", Sift.type.caption, c.muted, Modifier.fillMaxWidth().press(shape = RoundedCornerShape(12.dp)) { request = ex }.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    if (vm.drafting) "Drafting…" else if (vm.drafts.isEmpty()) "Draft rule" else "Draft again",
                    onClick = { vm.draftRules(request) }, primary = vm.drafts.isEmpty(), icon = Icons.Chip,
                    enabled = request.isNotBlank() && !vm.drafting, modifier = Modifier.weight(1f),
                )
                if (vm.drafting) {
                    Spacer(Modifier.width(12.dp))
                    Spinner(18.dp, c.accent)
                }
            }
            vm.draftError?.let { T(it, Sift.type.caption, c.danger, Modifier.padding(start = 8.dp, top = 8.dp)) }
            vm.draftNote?.let { T(it, Sift.type.caption, c.muted, Modifier.padding(start = 8.dp, top = 10.dp)) }
        } else {
            T("Add an NVIDIA API key in Settings to describe rules in your own words.", Sift.type.caption, c.muted, Modifier.padding(start = 4.dp, bottom = 10.dp))
        }
        vm.drafts.forEach { d ->
            Spacer(Modifier.height(12.dp))
            DraftCard(vm, d, canRemove = vm.drafts.size > 1 || aiReady)
        }
        Spacer(Modifier.height(12.dp))
        T(
            if (vm.drafts.isEmpty()) "Or write one yourself" else "+ Add another rule",
            Sift.type.caption, c.muted, Modifier.press(shape = CircleShape) { vm.addBlankDraft() }.padding(8.dp),
        )
    }
    if (vm.drafts.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        val ready = vm.drafts.count { it.pattern.isNotBlank() && it.tag.isNotBlank() }
        Button(
            if (ready > 1) "Save $ready rules" else "Save rule", modifier = Modifier.fillMaxWidth(), enabled = ready > 0,
            onClick = { vm.saveDrafts() },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftCard(vm: AppViewModel, d: DraftRule, canRemove: Boolean) {
    val c = Sift.colors
    val tags by vm.tags.collectAsStateWithLifecycle()
    val isNewTag = d.tag.isNotBlank() && tags.none { it.name.equals(d.tag.trim(), ignoreCase = true) }
    val regexError = d.type == RuleType.REGEX && d.pattern.isNotBlank() && runCatching { Regex(d.pattern) }.isFailure
    var matches by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(d.type, d.pattern) {
        matches = null
        delay(250) // wait for typing to settle
        matches = vm.countMatches(d.type, d.pattern)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(glass()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Segmented(listOf("Sender", "Text", "Regex"), d.type) { vm.updateDraft(d.copy(type = it)) } }
            if (canRemove) IconButton(Icons.Close, { vm.drafts.remove(d) }, filled = false, tint = c.muted)
        }
        Spacer(Modifier.height(12.dp))
        Field(
            d.pattern, { vm.updateDraft(d.copy(pattern = it)) },
            when (d.type) { RuleType.SENDER -> "e.g. AMAZON or 98765"; RuleType.KEYWORD -> "e.g. delivered"; else -> "e.g. (?i)flat \\d+% off" },
            Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
        T(
            when {
                regexError -> "That regex doesn't compile"
                d.pattern.isBlank() -> " "
                matches == null -> "Counting matches…"
                else -> "Matches ${matches} message${if (matches == 1) "" else "s"} you already have"
            },
            Sift.type.caption, if (regexError) c.danger else c.muted, Modifier.padding(start = 8.dp, top = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
        T("Tag as", Sift.type.caption, c.muted, Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { t -> Chip(t.name, t.name.equals(d.tag.trim(), ignoreCase = true), { vm.updateDraft(d.copy(tag = t.name)) }, dot = Color(t.color)) }
            if (isNewTag) Chip("New: ${d.tag.trim()}", true, {}, dot = c.accent)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiKeySheet(vm: AppViewModel, dismiss: () -> Unit) {
    var key by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.clearAiTest() }
    var model by remember { mutableStateOf(vm.aiModel) }
    SheetTitle("AI provider", "NVIDIA build (build.nvidia.com) — free API key, OpenAI-compatible")
    Field(
        key, { key = it }, if (vm.hasApiKey) "Key saved — paste to replace" else "nvapi-…",
        Modifier.fillMaxWidth(), secret = true, leading = Icons.Lock,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    Spacer(Modifier.height(12.dp))
    Field(model, { model = it }, Prefs.DEFAULT_MODEL, Modifier.fillMaxWidth(), leading = Icons.Chip, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
    Spacer(Modifier.height(12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Prefs.SUGGESTED_MODELS.forEach { m -> Chip(m.substringAfter('/'), model == m, { model = m }) }
    }
    Spacer(Modifier.height(8.dp))
    T("Bolt is fast; Lightning and GPT-OSS think first, so they're slower. If a model isn't on your account, Sift switches to one that is.", Sift.type.caption, Sift.colors.muted, Modifier.padding(start = 8.dp))
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button("Test", primary = false, icon = Icons.Chip, enabled = !vm.aiTesting, onClick = { vm.testAi(key, model) })
        Spacer(Modifier.width(12.dp))
        if (vm.aiTesting) Spinner(16.dp, Sift.colors.accent)
        vm.aiTest?.let { T(it, Sift.type.caption, if (it.startsWith("Works")) Sift.colors.text else Sift.colors.danger, Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (vm.hasApiKey) {
            Button("Remove key", primary = false, modifier = Modifier.weight(1f), onClick = { vm.setApiKey(""); vm.setAi(false); dismiss() })
        }
        Button("Save", modifier = Modifier.weight(1f), onClick = {
            if (key.isNotBlank()) vm.setApiKey(key)
            vm.setModel(model)
            dismiss()
        })
    }
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().press(scale = 0.98f, shape = RoundedCornerShape(16.dp), onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, Sift.colors.muted, 19.dp)
        Spacer(Modifier.width(16.dp))
        T(label, Sift.type.label)
    }
}

/** Long-press on a conversation. */
@Composable
private fun ThreadActionsSheet(vm: AppViewModel, s: SheetState.ThreadActions, dismiss: () -> Unit) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val row = s.row
    SheetTitle(s.name, row.snippet.replace('\n', ' ').take(80))
    ActionRow(if (row.unread > 0) Icons.CheckCheck else Icons.Inbox, if (row.unread > 0) "Mark as read" else "Mark as unread") {
        vm.toggleRead(row); dismiss()
    }
    if (tab == dev.khushal.sift.ARCHIVED) {
        ActionRow(Icons.Inbox, "Move back to inbox") { vm.unarchive(row, s.name); dismiss() }
    } else {
        ActionRow(Icons.Archive, "Archive") { vm.archive(row, s.name); dismiss() }
    }
    ActionRow(Icons.Tag, "Tag everything from ${s.name}") {
        vm.sheet = SheetState.Retag(row.threadKey, s.name, null, row.tagId)
    }
}

/** Pick a color scheme. Tapping one applies it right away so you can compare. */
@Composable
private fun ThemeSheet(vm: AppViewModel) {
    val scroll = rememberScrollState()
    SheetTitle("Theme", "Changes the app and its icon")
    Column(Modifier.heightIn(max = 460.dp).fadingEdges(scroll).verticalScroll(scroll)) { ThemeList(vm) }
}

/** Every theme with its icon and palette; tapping one applies it straight away. */
@Composable
fun ThemeList(vm: AppViewModel) {
    val c = Sift.colors
    Column {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        Themes.choices(ctx).forEach { p ->
            val pc = if (c.dark) p.dark else p.light
            val selected = p.key == vm.themeKey
            val border by androidx.compose.animation.animateColorAsState(if (selected) c.line else androidx.compose.ui.graphics.Color.Transparent, label = "themeSel")
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).press(scale = 0.98f, shape = RoundedCornerShape(20.dp)) { vm.chooseTheme(p.key) }
                    .clip(RoundedCornerShape(20.dp)).border(2.dp, border, RoundedCornerShape(20.dp))
                    .background(if (selected) glass(selected = true) else androidx.compose.ui.graphics.Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A tiny preview of that theme's icon.
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(pc.chrome).border(1.dp, pc.line, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) { LogoGlyph(30.dp, pc.accent, pc.accent2) }
                Spacer(Modifier.width(12.dp))
                T(p.name, Sift.type.label, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    listOf(pc.bg, pc.surfaceHi, pc.accent, pc.accent2).forEach { col ->
                        Box(Modifier.size(24.dp).clip(CircleShape).border(2.dp, c.surface, CircleShape).background(col))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { if (selected) Icon(Icons.Check, c.text, 16.dp) }
            }
        }
    }
}

@Composable
private fun BillActionsSheet(vm: AppViewModel, a: dev.khushal.sift.data.AlertEntity, dismiss: () -> Unit) {
    SheetTitle(a.biller, dev.khushal.sift.classify.BillKind.label(a.kind) + " · " + dueLabel(a.dueDay))
    ActionRow(Icons.Check, "Mark as paid") { vm.setBill(a, dev.khushal.sift.data.AlertStatus.DONE); dismiss() }
    ActionRow(Icons.Close, "Not a bill") { vm.notABill(a, wholeSender = false); dismiss() }
    ActionRow(Icons.Trash, "Never find bills from ${a.biller}") { vm.notABill(a, wholeSender = true); dismiss() }
    ActionRow(Icons.Reply, "Open the message") { dismiss(); vm.open(dev.khushal.sift.Screen.Thread(a.threadKey)) }
}

@Composable
private fun TxnActionsSheet(vm: AppViewModel, s: SheetState.TxnActions, dismiss: () -> Unit) {
    val t = s.txn
    SheetTitle(t.counterparty ?: s.sender, (if (t.credit) "+" else "−") + dev.khushal.sift.notify.BillReminders.rupees(t.amount))
    ActionRow(Icons.Close, "Not a transaction") { vm.notATxn(t, wholeSender = false, senderName = s.sender); dismiss() }
    ActionRow(Icons.Trash, "Ignore all from ${s.sender}") { vm.notATxn(t, wholeSender = true, senderName = s.sender); dismiss() }
    ActionRow(Icons.Reply, "Open the message") { dismiss(); vm.open(dev.khushal.sift.Screen.Thread(t.threadKey)) }
}

/** Everything running in the background, each with its own progress. Closes itself when done. */
@Composable
private fun ActivitySheet(vm: AppViewModel, dismiss: () -> Unit) {
    val c = Sift.colors
    val tasks by vm.activity.collectAsStateWithLifecycle()
    LaunchedEffect(tasks.isEmpty()) { if (tasks.isEmpty()) { delay(600); dismiss() } }
    SheetTitle("Working in the background", if (tasks.isEmpty()) "All done" else "${tasks.size} job${if (tasks.size == 1) "" else "s"} running · keeps going if you leave the app")
    tasks.forEach { t ->
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner(14.dp, c.accent)
                Spacer(Modifier.width(12.dp))
                T(t.label, Sift.type.label, modifier = Modifier.weight(1f))
                T(t.fraction?.let { "${(it * 100).toInt()}%" } ?: "", Sift.type.caption, c.muted)
            }
            Spacer(Modifier.height(8.dp))
            ProgressBar(t.fraction)
            if (t.total > 0) T("%,d of %,d".format(t.done, t.total), Sift.type.caption, c.faint, Modifier.padding(top = 8.dp))
        }
    }
}

