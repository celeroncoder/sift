package dev.khushal.sift.ui

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.MoneySummary
import dev.khushal.sift.Screen
import dev.khushal.sift.classify.TxnKind
import dev.khushal.sift.data.DefaultTags
import dev.khushal.sift.data.TxnEntity
import dev.khushal.sift.localDate
import dev.khushal.sift.notify.BillReminders.rupees
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val credit = Color(0xFF6FD6A0)
private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

/** ₹1.2L / ₹12.3k for tight spaces. */
fun compactRupees(v: Double): String = when {
    v >= 1_00_00_000 -> "₹%.1fCr".format(v / 1_00_00_000)
    v >= 1_00_000 -> "₹%.1fL".format(v / 1_00_000)
    v >= 1_000 -> "₹%.1fk".format(v / 1_000)
    else -> "₹%.0f".format(v)
}.replace(".0", "")

/** The Money tab: this month's spending overview, on its own. */
@Composable
fun MoneyScreen(vm: AppViewModel) {
    val bottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp + LocalActivityInset.current
    Column(Modifier.fillMaxSize()) {
        TopBar {
            LargeTitle("Money") { ActivityButton(vm) }
            Spacer(Modifier.height(Space.gap))
        }
        MoneyView(vm, bottom)
    }
}

@Composable
fun MoneyView(vm: AppViewModel, bottom: Dp) {
    val c = Sift.colors
    val money by vm.money.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val first by vm.firstTxnMonth.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val list = rememberLazyListState()

    LazyColumn(
        Modifier.fillMaxSize().fadingEdges(list), state = list,
        contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "month") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val canBack = first?.let { month.isAfter(it) } ?: false
                IconButton(Icons.ChevronLeft, { if (canBack) vm.shiftMonth(-1) }, filled = false, tint = if (canBack) c.text else c.faint)
                T(month.format(monthFmt), Sift.type.heading, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
                val canForward = month.isBefore(YearMonth.now())
                IconButton(Icons.Chevron, { if (canForward) vm.shiftMonth(1) }, filled = false, tint = if (canForward) c.text else c.faint)
            }
        }
        val m = money
        if (m == null || m.month != month) {
            // Skeleton in the shape of the real layout instead of a centred spinner.
            item { MoneySkeleton() }
            return@LazyColumn
        }
        if (m.txns.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(24.dp)).background(c.surface), contentAlignment = Alignment.Center) {
                        Icon(Icons.Wallet, c.muted, 26.dp)
                    }
                    Spacer(Modifier.height(16.dp))
                    T("No transactions in ${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}", Sift.type.heading)
                    Spacer(Modifier.height(4.dp))
                    T("Bank, card and UPI messages show up here.", Sift.type.caption, c.muted)
                }
            }
            return@LazyColumn
        }

        item(key = "kpis") { Kpis(m) }
        item(key = "chart") { DailyChart(m) }
        if (m.merchants.isNotEmpty()) item(key = "merchants") { Merchants(m) }
        if (m.accounts.isNotEmpty()) item(key = "accounts") { Accounts(m) }
        if (m.modes.size > 1) item(key = "modes") { Modes(m) }
        item(key = "txnHeader") { SectionLabel("Transactions · ${m.txns.size}", Modifier.padding(top = 8.dp)) }
        items(m.txns, key = { it.id }) { t ->
            val sender = senders[t.threadKey]?.displayName ?: t.threadKey.substringAfter(':')
            TxnRow(t, sender, onLongClick = { vm.sheet = dev.khushal.sift.SheetState.TxnActions(t, sender) }) { vm.open(Screen.Thread(t.threadKey)) }
        }
        if (m.cardPayments > 0) item(key = "note") {
            T(
                "Card and bill payment confirmations (${rupees(m.cardPayments)}) are left out of the totals, so nothing is counted twice. " +
                    "Duplicate alerts for the same payment are counted once. Long-press anything that isn't a real transaction.",
                Sift.type.caption, c.muted, Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun Kpis(m: MoneySummary) {
    val c = Sift.colors
    val prevName = m.month.minusMonths(1).month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Kpi("Spent", rupees(m.spent), delta(m.spent, m.prevSpent, prevName), c.text, Modifier.weight(1f))
            Kpi("Received", rupees(m.received), delta(m.received, m.prevReceived, prevName), ink(credit), Modifier.weight(1f))
        }
        val days = if (m.month == YearMonth.now()) LocalDate.now().dayOfMonth else m.month.lengthOfMonth()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Net", (if (m.net < 0) "−" else "+") + compactRupees(abs(m.net)), Modifier.weight(1f))
            Stat("Transactions", m.count.toString(), Modifier.weight(1f))
            Stat("Per day", compactRupees(m.spent / days), Modifier.weight(1f))
        }
        m.biggest?.let { b ->
            T(
                "Biggest spend: ${rupees(b.amount)}${b.counterparty?.let { " to $it" } ?: ""} on ${b.date.localDate().format(dayFmt)}",
                Sift.type.caption, c.muted, Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun delta(cur: Double, prev: Double, prevName: String): String? {
    if (prev <= 0) return null
    val pct = ((cur - prev) / prev * 100).toInt()
    return when {
        pct > 0 -> "↑ $pct% vs $prevName"
        pct < 0 -> "↓ ${-pct}% vs $prevName"
        else -> "Same as $prevName"
    }
}

@Composable
private fun Kpi(label: String, value: String, sub: String?, color: Color, modifier: Modifier) {
    val c = Sift.colors
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        T(label.uppercase(), Sift.type.overline, c.muted)
        Spacer(Modifier.height(8.dp))
        T(value, Sift.type.title, color, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        T(sub ?: " ", Sift.type.caption, c.muted, maxLines = 1)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val c = Sift.colors
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(c.surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
        T(label, Sift.type.caption, c.muted)
        Spacer(Modifier.height(2.dp))
        T(value, Sift.type.bodyStrong, maxLines = 1)
    }
}

@Composable
private fun DailyChart(m: MoneySummary) {
    val c = Sift.colors
    var selected by remember(m.month) { mutableStateOf<Int?>(null) }
    val max = m.daily.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val todayIndex = if (m.month == YearMonth.now()) LocalDate.now().dayOfMonth - 1 else m.daily.size
    val peak = m.daily.indices.maxByOrNull { m.daily[it] }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("SPENDING BY DAY", Sift.type.overline, c.muted, Modifier.weight(1f))
            T("max ${compactRupees(max)}", Sift.type.caption, c.faint)
        }
        Spacer(Modifier.height(16.dp))
        Canvas(
            Modifier.fillMaxWidth().height(110.dp).pointerInput(m.month) {
                detectTapGestures { pos ->
                    val i = (pos.x / (size.width / m.daily.size)).toInt().coerceIn(0, m.daily.size - 1)
                    selected = if (selected == i) null else i
                }
            },
        ) {
            val slot = size.width / m.daily.size
            val bar = (slot * 0.62f).coerceAtLeast(2f)
            m.daily.forEachIndexed { i, v ->
                val x = i * slot + (slot - bar) / 2
                if (i > todayIndex) {
                    drawCircle(c.line, 1.5.dp.toPx(), Offset(x + bar / 2, size.height - 1.5.dp.toPx()))
                } else if (v <= 0) {
                    drawRoundRect(c.line, Offset(x, size.height - 2.dp.toPx()), Size(bar, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                } else {
                    val h = (v / max * (size.height - 4.dp.toPx())).toFloat().coerceAtLeast(3.dp.toPx())
                    val color = if (selected == null || selected == i) c.accent else c.accent.copy(alpha = 0.35f)
                    drawRoundRect(color, Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 2.5f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            T("1", Sift.type.caption, c.faint, Modifier.weight(1f))
            T("15", Sift.type.caption, c.faint, Modifier.weight(1f))
            T(m.daily.size.toString(), Sift.type.caption, c.faint)
        }
        Spacer(Modifier.height(8.dp))
        val s = selected
        T(
            when {
                s != null -> "${m.month.atDay(s + 1).format(dayFmt)} · ${if (m.daily[s] > 0) rupees(m.daily[s]) + " spent" else "nothing spent"}"
                peak != null && m.daily[peak] > 0 -> "Busiest day: ${m.month.atDay(peak + 1).format(dayFmt)} · ${rupees(m.daily[peak])}. Tap a bar for that day."
                else -> "No spending yet this month."
            },
            Sift.type.caption, c.muted,
        )
    }
}

@Composable
private fun Merchants(m: MoneySummary) {
    val c = Sift.colors
    val top = m.merchants.first().amount
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        T("WHERE IT WENT", Sift.type.overline, c.muted)
        Spacer(Modifier.height(12.dp))
        m.merchants.forEachIndexed { i, p ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(p.name, Sift.type.label, modifier = Modifier.weight(1f), maxLines = 1)
                T("${p.count}×", Sift.type.caption, c.faint)
                Spacer(Modifier.width(12.dp))
                T(rupees(p.amount), Sift.type.label)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.line)) {
                Box(Modifier.fillMaxWidth((p.amount / top).toFloat().coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(c.accent))
            }
        }
    }
}

@Composable
private fun Accounts(m: MoneySummary) {
    val c = Sift.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        T("ACCOUNTS AND CARDS", Sift.type.overline, c.muted)
        Spacer(Modifier.height(12.dp))
        m.accounts.take(6).forEachIndexed { i, a ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(a.label, Sift.type.label, modifier = Modifier.weight(1f), maxLines = 1)
                if (a.received > 0) {
                    T("+" + compactRupees(a.received), Sift.type.caption, ink(credit))
                    Spacer(Modifier.width(12.dp))
                }
                T("−" + compactRupees(a.spent), Sift.type.caption, if (a.spent > 0) c.text else c.faint)
            }
        }
    }
}

@Composable
private fun Modes(m: MoneySummary) {
    val c = Sift.colors
    val total = m.modes.sumOf { it.amount }.takeIf { it > 0 } ?: return
    val colors = DefaultTags.palette
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        T("HOW YOU PAID", Sift.type.overline, c.muted)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            m.modes.forEachIndexed { i, p ->
                Box(Modifier.weight((p.amount / total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(Color(colors[i % colors.size])))
            }
        }
        Spacer(Modifier.height(12.dp))
        m.modes.forEachIndexed { i, p ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(Color(colors[i % colors.size]), 8.dp)
                Spacer(Modifier.width(8.dp))
                T(p.name, Sift.type.caption, modifier = Modifier.weight(1f))
                T("${(p.amount / total * 100).toInt()}% · ${compactRupees(p.amount)}", Sift.type.caption, c.muted)
            }
        }
    }
}

@Composable
private fun TxnRow(t: TxnEntity, sender: String, onLongClick: () -> Unit, onClick: () -> Unit) {
    val c = Sift.colors
    val cardPayment = TxnKind.excluded(t.kind)
    val color = when {
        cardPayment -> c.muted
        t.credit -> ink(credit)
        else -> c.text
    }
    Row(
        Modifier.fillMaxWidth().press(scale = 0.99f, onLongClick = onLongClick, shape = RoundedCornerShape(16.dp), onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (t.credit && !cardPayment) credit.copy(alpha = 0.16f) else c.surface),
            contentAlignment = Alignment.Center,
        ) { Icon(if (t.credit) Icons.ArrowDown else Icons.ArrowUp, color, 16.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(
                when {
                    t.kind == TxnKind.CARD_PAYMENT -> "Card bill payment"
                    t.kind == TxnKind.BILL_PAYMENT -> "Bill paid · $sender"
                    t.kind == TxnKind.REFUND -> "Refund" + (t.counterparty?.let { " · $it" } ?: "")
                    else -> t.counterparty ?: sender
                },
                Sift.type.label, maxLines = 1,
            )
            val account = if (t.account != null) "$sender ••${t.account.takeLast(4)}" else sender
            T(listOfNotNull(t.date.localDate().format(dayFmt), account, t.mode).joinToString(" · "), Sift.type.caption, c.muted, maxLines = 1)
        }
        T((if (t.credit) "+" else "−") + rupees(t.amount), Sift.type.bodyStrong, color)
    }
}

@Composable
private fun MoneySkeleton() {
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.5f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse), label = "a",
    )
    @Composable fun block(h: androidx.compose.ui.unit.Dp, m: Modifier = Modifier) =
        Box(m.height(h).clip(RoundedCornerShape(24.dp)).graphicsLayer { alpha = pulse }.background(glass()))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { block(96.dp, Modifier.weight(1f)); block(96.dp, Modifier.weight(1f)) }
        block(180.dp, Modifier.fillMaxWidth())
        block(140.dp, Modifier.fillMaxWidth())
    }
}

