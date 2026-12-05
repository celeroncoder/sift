package dev.khushal.sift.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.ingest.Activity
import dev.khushal.sift.Screen
import dev.khushal.sift.SheetState
import dev.khushal.sift.classify.RuleType
import dev.khushal.sift.data.Notify
import dev.khushal.sift.data.TagEntity

object SettingsPage {
    const val APPEARANCE = "appearance"
    const val TAGS = "tags"
    const val RULES = "rules"
    const val AI = "ai"
    const val ADVANCED = "advanced"
    const val SWIPE = "swipe"

    fun title(page: String?) = when (page) {
        APPEARANCE -> "Appearance"
        TAGS -> "Tags & notifications"
        RULES -> "Rules"
        AI -> "AI sorting"
        ADVANCED -> "Advanced"
        SWIPE -> "Swipe actions"
        else -> "Settings"
    }
}

/** Settings is a short menu; each entry opens its page in a tall drawer ([SettingsDrawer]). */
@Composable
fun SettingsScreen(vm: AppViewModel, @Suppress("UNUSED_PARAMETER") page: String? = null) {
    val nav = WindowInsets.navigationBars.asPaddingValues()
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        TopBar {
            ScreenHeader("Settings", onBack = { vm.back() }) { ActivityButton(vm) }
        }
        Column(
            Modifier.fadingEdges(scroll).verticalScroll(scroll)
                .padding(start = Space.gutter, end = Space.gutter, top = 16.dp, bottom = nav.calculateBottomPadding() + 24.dp + LocalActivityInset.current),
        ) { SettingsMenu(vm) }
    }
}

/** One settings page inside the tall drawer: round back button, centred title, scrolling content. */
@Composable
fun ColumnScope.SettingsDrawer(vm: AppViewModel, page: String, close: () -> Unit) {
    val scroll = rememberScrollState()
    DrawerHeader(SettingsPage.title(page), close)
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier.weight(1f).fadingEdges(scroll).verticalScroll(scroll).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (page) {
            SettingsPage.APPEARANCE -> AppearancePage(vm)
            SettingsPage.TAGS -> TagsPage(vm)
            SettingsPage.SWIPE -> SwipePage(vm)
            SettingsPage.RULES -> RulesPage(vm)
            SettingsPage.AI -> AiPage(vm)
            SettingsPage.ADVANCED -> AdvancedPage(vm)
        }
    }
}

@Composable
private fun SettingsMenu(vm: AppViewModel) {
    val c = Sift.colors
    val tags by vm.tags.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val bills by vm.upcoming.collectAsStateWithLifecycle()
    val palette = Themes.resolve(androidx.compose.ui.platform.LocalContext.current, vm.themeKey)
    fun open(p: String) { vm.sheet = SheetState.Page(p) }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Group {
            SettingRow(Icons.Palette, "Appearance", palette.name, onClick = { open(SettingsPage.APPEARANCE) })
            Hairline(52.dp)
            SettingRow(Icons.Tag, "Tags & notifications", "${tags.size} tags", onClick = { open(SettingsPage.TAGS) })
            Hairline(52.dp)
            SettingRow(Icons.Hand, "Swipe actions", "${swipeLabel(vm.swipeRight)} · ${swipeLabel(vm.swipeLeft)}", onClick = { open(SettingsPage.SWIPE) })
            Hairline(52.dp)
            SettingRow(Icons.Filter, "Rules", if (rules.isEmpty()) "None" else "${rules.size}", onClick = { open(SettingsPage.RULES) })
            Hairline(52.dp)
            SettingRow(Icons.Calendar, "Bills and dues", if (bills.isEmpty()) null else "${bills.size} upcoming", onClick = { vm.open(Screen.Bills) })
        }
        Group {
            SettingRow(Icons.Chip, "AI sorting", if (vm.aiEnabled && vm.hasApiKey) "On" else "Off", onClick = { open(SettingsPage.AI) })
        }
        Group {
            SettingRow(Icons.Sliders, "Advanced", onClick = { open(SettingsPage.ADVANCED) })
        }
        T("Sift ${dev.khushal.sift.BuildConfig.VERSION_NAME}", Sift.type.caption, c.faint, Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun AppearancePage(vm: AppViewModel) {
    Group {
        Box(Modifier.padding(12.dp)) {
            Segmented(listOf("System", "Light", "Dark"), vm.appearance.ordinal) { vm.chooseAppearance(Appearance.entries[it]) }
        }
        Hairline(16.dp)
        SettingRow(Icons.Palette, "App icon follows theme", trailing = { Toggle(vm.themedIcon) { vm.chooseThemedIcon(it) } })
    }
    Spacer(Modifier.height(16.dp))
    SectionLabel("Theme")
    Group { Box(Modifier.padding(4.dp)) { ThemeList(vm) } }
}

@Composable
private fun TagsPage(vm: AppViewModel) {
    val tags by vm.tags.collectAsStateWithLifecycle()
    Group {
        tags.forEachIndexed { i, t ->
            if (i > 0) Hairline(52.dp)
            TagRow(t, vm)
        }
        Hairline(52.dp)
        SettingRow(Icons.Plus, "New tag", onClick = { vm.pushSheet(SheetState.NewTag) })
    }
}

private val swipeOptions = listOf("read" to "Read / unread", "archive" to "Archive", "spam" to "Spam", "none" to "None")

fun swipeLabel(key: String) = when (key) { "read" -> "Read"; "archive" -> "Archive"; "spam" -> "Spam"; else -> "None" }

/** Live previews of both swipes, then a picker for each side. */
@Composable
private fun SwipePage(vm: AppViewModel) {
    SectionLabel("Swipe right")
    SwipePreview(vm.swipeRight, fromLeft = true)
    Spacer(Modifier.height(8.dp))
    SectionLabel("Swipe left")
    SwipePreview(vm.swipeLeft, fromLeft = false)
    Spacer(Modifier.height(16.dp))
    Group {
        PickerRow("Swipe right", swipeOptions, vm.swipeRight, vm::chooseSwipeRight)
        Hairline(16.dp)
        PickerRow("Swipe left", swipeOptions, vm.swipeLeft, vm::chooseSwipeLeft)
    }
    Note("Swipe past the halfway mark and let go to run the action. In Archived, swiping left always moves a conversation back to the inbox.")
}

/** A sample conversation, shown mid-swipe with the action it would run. */
@Composable
private fun SwipePreview(action: String, fromLeft: Boolean) {
    val c = Sift.colors
    val (icon, label, color) = when (action) {
        "read" -> Triple(Icons.CheckCheck, "Read", c.accent)
        "archive" -> Triple(Icons.Archive, "Archive", c.accent2)
        "spam" -> Triple(Icons.Ban, "Spam", c.danger)
        else -> Triple(null, "", c.surface)
    }
    @Composable fun block() = Column(
        Modifier.width(96.dp).fillMaxHeight().background(color.copy(alpha = 0.9f)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val fg = if (color.luminance() > 0.45f) Color(0xFF0C0D0F) else Color.White
        Icon(icon!!, fg, 20.dp)
        Spacer(Modifier.height(4.dp))
        T(label, Sift.type.caption, fg)
    }
    @Composable fun RowScope.sample() = Row(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar("Sift", c.muted, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            T("Sift", Sift.type.bodyStrong, maxLines = 1)
            T("Swipe a conversation to try it", Sift.type.caption, c.muted, maxLines = 1)
        }
    }
    Row(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(24.dp)).background(c.surface)) {
        if (icon != null && fromLeft) block()
        sample()
        if (icon != null && !fromLeft) block()
    }
}

@Composable
private fun RulesPage(vm: AppViewModel) {
    val c = Sift.colors
    val tags by vm.tags.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val tagsById = tags.associateBy { it.id }
    Group {
        rules.forEachIndexed { i, r ->
            if (i > 0) Hairline()
            val tag = tagsById[r.tagId]
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(
                        when (r.type) { RuleType.SENDER -> "Sender contains"; RuleType.KEYWORD -> "Text contains"; else -> "Text matches regex" },
                        Sift.type.caption, c.muted,
                    )
                    T(r.pattern, Sift.type.label, maxLines = 1)
                }
                if (tag != null) TagPill(tag.name, Color(tag.color))
                IconButton(Icons.Trash, { vm.deleteRule(r) }, filled = false, tint = c.muted)
            }
        }
        if (rules.isNotEmpty()) Hairline(52.dp)
        SettingRow(Icons.Plus, "New rule", onClick = { vm.startRuleSheet() })
    }
}

@Composable
private fun AiPage(vm: AppViewModel) {
    val c = Sift.colors
    val pending by vm.pendingAi.collectAsStateWithLifecycle()
    val activity by vm.activity.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val aiError by vm.aiError.collectAsStateWithLifecycle()
    val aiTask = activity.firstOrNull { it.id == Activity.AI }
    Group {
        SettingRow(Icons.Chip, "Use AI for undecided messages", trailing = { Toggle(vm.aiEnabled) { vm.setAi(it) } })
        Hairline(52.dp)
        SettingRow(Icons.Lock, "NVIDIA API key", if (vm.hasApiKey) "Saved" else "Not set", onClick = { vm.pushSheet(SheetState.ApiKey) })
        Hairline(52.dp)
        SettingRow(Icons.Chip, "Model", vm.aiModel.substringAfter('/'), onClick = { vm.pushSheet(SheetState.ApiKey) })
    }
    Spacer(Modifier.height(16.dp))
    Group {
        SettingRow(
            Icons.Refresh, "Sort undecided now",
            aiTask?.let { t -> t.label + (t.fraction?.let { " · ${(it * 100).toInt()}%" } ?: "") }
                ?: aiError?.let { "Stopped: $it" }
                ?: "$pending waiting",
            onClick = if (vm.aiEnabled && vm.hasApiKey && pending > 0 && aiTask == null) ({ vm.classifyBacklog() }) else null,
            trailing = aiTask?.let { { Spinner(16.dp, c.accent) } },
        )
        aiTask?.let { ProgressBar(it.fraction, Modifier.padding(start = 52.dp, end = 16.dp, bottom = 12.dp)) }
        Hairline(52.dp)
        SettingRow(Icons.Gauge, "Usage", usage?.let { "${it.requests} requests this month" }, onClick = { vm.open(Screen.AiUsage) })
        Hairline(52.dp)
        SettingRow(Icons.Eye, "What was sent", onClick = { vm.open(Screen.AiLog) })
    }
    Note("Codes, numbers, amounts and links are removed before anything is sent.")
}

@Composable
private fun AdvancedPage(vm: AppViewModel) {
    val c = Sift.colors
    val count by vm.messageCount.collectAsStateWithLifecycle()
    val activity by vm.activity.collectAsStateWithLifecycle()
    val resortTask = activity.firstOrNull { it.id == Activity.RESORT }
    Group {
        SettingRow(Icons.Eye, "Logos and contact photos", trailing = { Toggle(vm.logosEnabled) { vm.chooseLogos(it) } })
        if (dev.khushal.sift.BuildConfig.SENTRY_DSN.isNotBlank()) {
            Hairline(52.dp)
            SettingRow(Icons.Gauge, "Send crash reports", trailing = { Toggle(vm.crashReports) { vm.chooseCrashReports(it) } })
            if (dev.khushal.sift.BuildConfig.DEBUG) {
                Hairline(52.dp)
                SettingRow(Icons.Refresh, "Send a test report", "Debug build", onClick = {
                    io.sentry.Sentry.captureException(IllegalStateException("Sift test report"))
                })
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Group {
        SettingRow(
            Icons.Refresh, "Re-run rules on all messages", resortTask?.label,
            onClick = if (resortTask == null) ({ vm.reclassify() }) else null,
            trailing = resortTask?.let { { Spinner(16.dp, c.accent) } },
        )
        Hairline(52.dp)
        SettingRow(Icons.Inbox, "Re-import from phone", "%,d messages".format(count), onClick = { vm.syncNow(full = true) })
    }
}


@Composable
private fun Note(text: String) {
    T(text, Sift.type.caption, Sift.colors.muted, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
}

@Composable
private fun TagRow(t: TagEntity, vm: AppViewModel) {
    val c = Sift.colors
    Row(
        Modifier.fillMaxWidth().press(scale = 0.99f) { vm.pushSheet(SheetState.EditTag(t)) }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { Dot(Color(t.color), 12.dp) }
        Spacer(Modifier.width(12.dp))
        T(t.name, Sift.type.label, modifier = Modifier.weight(1f), maxLines = 1)
        T(Notify.label(t.notify) + if (t.showInInbox) "" else " · Hidden", Sift.type.body, c.muted, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Chevron, c.faint, 16.dp)
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Sift.colors
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.press(scale = 0.99f, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { Icon(icon, c.muted, 18.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, Sift.type.label, if (onClick == null && trailing == null) c.muted else c.text)
            if (subtitle != null) T(subtitle, Sift.type.caption, c.muted, maxLines = 2)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.Chevron, c.faint, 16.dp)
        }
    }
}
