package dev.khushal.sift.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.ingest.Activity
import dev.khushal.sift.ingest.ImportState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.delay
import dev.khushal.sift.Screen
import dev.khushal.sift.TABS
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.core.animateFloatAsState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@Composable
fun App(vm: AppViewModel) {
    val c = Sift.colors
    use24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    Box(Modifier.fillMaxSize().background(c.bg)) {
        val import by vm.importState.collectAsStateWithLifecycle()
        val quick = import as? ImportState.Quick
        // Keep the sorting screen up long enough for one pass of the animation, so it never just flashes.
        var showQuick by remember { mutableStateOf(quick != null || (!vm.prefs.imported && import == ImportState.Idle)) }
        var quickSince by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var quickCount by remember { mutableIntStateOf(0) }
        if (quick != null) quickCount = quick.count
        LaunchedEffect(quick != null) {
            if (quick != null) {
                showQuick = true
                quickSince = System.currentTimeMillis()
            } else if (showQuick) {
                delay((MIN_SORT_SCREEN_MS - (System.currentTimeMillis() - quickSince)).coerceAtLeast(0))
                showQuick = false
            }
        }

        if (!vm.hasPermission) {
            Onboarding(vm)
        } else if (showQuick) {
            Importing(quickCount)
        } else {
            val screen = vm.stack.last()
            BackHandler(vm.stack.size > 1 && vm.sheet == null) { vm.back() }
            val saveable = rememberSaveableStateHolder()
            val busy = vm.activity.collectAsStateWithLifecycle().value.isNotEmpty()
            val tabbed = screen in TABS
            val inset = (if (vm.undo != null) 72.dp else 0.dp) + (if (tabbed) NAV_INSET else 0.dp)
            CompositionLocalProvider(LocalActivityInset provides inset) {
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    if (initialState in TABS && targetState in TABS) {
                        // Switching tabs: a quiet crossfade, no direction.
                        fadeIn(tween(200)) togetherWith fadeOut(tween(140))
                    } else {
                        val dir = if (depth(targetState) >= depth(initialState)) 1 else -1
                        (slideInHorizontally(tween(240)) { dir * it / 6 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(200)) { -dir * it / 8 } + fadeOut(tween(140)))
                    }
                },
                label = "screen",
            ) { s ->
                // Keeps each screen's scroll position when you come back to it.
                saveable.SaveableStateProvider(s.toString()) {
                when (s) {
                    Screen.Inbox -> InboxScreen(vm)
                    is Screen.Thread -> ThreadScreen(vm, s.key, s.address)
                    Screen.Compose -> ComposeScreen(vm)
                    is Screen.Settings -> SettingsScreen(vm, s.page)
                    Screen.AiLog -> AiLogScreen(vm)
                    Screen.AiUsage -> AiUsageScreen(vm)
                    Screen.Bills -> BillsScreen(vm)
                    Screen.Money -> MoneyScreen(vm)
                }
                }
            }
            }
            // A soft fade from the page colour behind the floating bar, so rows don't read through it.
            val scrim by animateFloatAsState(if (tabbed) 1f else 0f, tween(200), label = "navScrim")
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 120.dp)
                    .graphicsLayer { alpha = scrim }
                    .background(Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.4f to c.bg)),
            )
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                UndoBar(vm.undo?.label, vm::runUndo)
                AnimatedVisibility(
                    tabbed,
                    enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                    exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(140)),
                ) {
                    Row(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(start = Space.gutter, end = Space.gutter, top = 4.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NavBar(
                            listOf(
                                NavItem(Icons.Message, "Messages", screen == Screen.Inbox) { vm.selectTab(Screen.Inbox) },
                                NavItem(Icons.Wallet, "Money", screen == Screen.Money) { vm.selectTab(Screen.Money) },
                                NavItem(Icons.Calendar, "Bills", screen == Screen.Bills) { vm.selectTab(Screen.Bills) },
                                NavItem(Icons.Settings, "Settings", screen is Screen.Settings) { vm.selectTab(Screen.Settings()) },
                            ),
                            Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        ComposeFab({ vm.open(Screen.Compose) })
                    }
                }
            }
            Sheets(vm)
        }
    }
}

private fun depth(s: Screen) = when (s) {
    Screen.Inbox, Screen.Money -> 0
    is Screen.Thread, Screen.Bills, Screen.Compose -> 1
    is Screen.Settings -> if (s.page == null) 1 else 2
    Screen.AiLog, Screen.AiUsage -> 3
}

/** Extra bottom padding lists add while the activity bar is showing, so it never covers content. */
val LocalActivityInset = compositionLocalOf { 0.dp }

/** Room the floating bottom bar takes on top-level screens (64 bar + 16 margins), added to [LocalActivityInset]. */
private val NAV_INSET = 80.dp


@Composable
private fun Onboarding(vm: AppViewModel) {
    val c = Sift.colors
    val context = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        vm.onPermissionsResult()
    }
    val permissions = buildList {
        add(Manifest.permission.READ_SMS)
        add(Manifest.permission.RECEIVE_SMS)
        add(Manifest.permission.RECEIVE_MMS)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
    ) {
        Spacer(Modifier.weight(1f))
        LogoMark(64.dp)
        Spacer(Modifier.height(28.dp))
        T("Your texts,\nsorted.", Sift.type.display)
        Spacer(Modifier.height(16.dp))
        T("Sift reads your SMS and files promotions and spam out of sight, so only the messages that matter reach you.", Sift.type.body, c.muted)
        Spacer(Modifier.height(32.dp))
        Promise(Icons.Eye, "Your messages stay put", "It never deletes or edits a message, and only sends what you write.")
        Promise(Icons.Lock, "Encrypted on this phone", "Stored in an encrypted database with a key locked in the Android Keystore.")
        Promise(Icons.Chip, "AI is opt-in", "Off by default. When on, only undecided messages go out, with codes and numbers stripped.")
        Spacer(Modifier.weight(1f))
        Button("Allow SMS access", onClick = { launcher.launch(permissions) }, modifier = Modifier.fillMaxWidth())
        if (asked && !vm.hasPermission) {
            Spacer(Modifier.height(12.dp))
            Button(
                "Open app settings", primary = false, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                },
            )
            Spacer(Modifier.height(8.dp))
            T("Android may block SMS access for sideloaded apps. In App info, open ⋮ → \"Allow restricted settings\", then grant SMS.", Sift.type.caption, c.muted)
        }
    }
}

@Composable
private fun Promise(icon: ImageVector, title: String, body: String) {
    val c = Sift.colors
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.surface), contentAlignment = Alignment.Center) {
            Icon(icon, c.text, 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, Sift.type.label)
            Spacer(Modifier.height(2.dp))
            T(body, Sift.type.caption, c.muted)
        }
    }
}

private const val MIN_SORT_SCREEN_MS = 2_600L

@Composable
private fun Importing(count: Int) {
    val c = Sift.colors
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        SiftAnimation()
        Spacer(Modifier.height(8.dp))
        T("Sorting your messages", Sift.type.title)
        Spacer(Modifier.height(8.dp))
        T(if (count == 0) "Starting with the newest…" else "%,d sorted".format(count), Sift.type.body, c.muted)
        Spacer(Modifier.height(4.dp))
        T("Older messages sort in the background.", Sift.type.caption, c.faint)
    }
}

private val time24 = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val time12 = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

/** Set from the system 12/24-hour preference when the UI starts. */
var use24Hour = true
private val timeFmt get() = if (use24Hour) time24 else time12
private val dayFmt = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
private val dateFmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val fullDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val longDayFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())

fun shortTime(ms: Long): String {
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(ms).atZone(zone)
    val today = LocalDate.now(zone)
    val days = ChronoUnit.DAYS.between(dt.toLocalDate(), today)
    return when {
        days == 0L -> dt.format(timeFmt)
        days in 1..6 -> dt.format(dayFmt)
        dt.year == today.year -> dt.format(dateFmt)
        else -> dt.format(fullDateFmt)
    }
}

fun clockTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt)

fun dayLabel(ms: Long): String {
    val zone = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (ChronoUnit.DAYS.between(d, today)) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> if (d.year == today.year) d.format(longDayFmt) else d.format(fullDateFmt)
    }
}
