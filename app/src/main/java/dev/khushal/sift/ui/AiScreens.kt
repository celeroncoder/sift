package dev.khushal.sift.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.Insights
import java.text.NumberFormat
import java.util.Locale

private fun n(v: Int) = NumberFormat.getIntegerInstance(Locale("en", "IN")).format(v)
private fun plural(v: Int, word: String) = "${n(v)} $word${if (v == 1) "" else "s"}"

@Composable
private fun Header(vm: AppViewModel, title: String) {
    TopBar {
        ScreenHeader(title, onBack = { vm.back() })
    }
}

/** What left the phone, grouped by sender. The raw requests are one tap away. */
@Composable
fun AiLogScreen(vm: AppViewModel) {
    val c = Sift.colors
    val sent by vm.sent.collectAsStateWithLifecycle()
    val raw by vm.aiLog.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(0) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp + LocalActivityInset.current
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        Header(vm, "What was sent")
        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Segmented(listOf("By sender", "Raw"), mode) { mode = it } }
        val s = sent
        if (s == null || (s.groups.isEmpty() && raw.isEmpty())) {
            Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
                T("Nothing has been sent to the AI yet.", Sift.type.body, c.muted)
            }
            return@Column
        }
        LazyColumn(
            Modifier.fadingEdges(list), state = list,
            contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = 12.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (mode == 0) {
                item {
                    T(
                        "${plural(s.messages, "message")} from ${plural(s.groups.size, "sender")}, in ${plural(s.requests, "request")}",
                        Sift.type.caption, c.muted, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                items(s.groups, key = { it.sender }) { g -> SenderCard(g) }
                if (s.rules.isNotEmpty()) item {
                    SectionLabel("Rule requests", Modifier.padding(top = 12.dp))
                    Group {
                        s.rules.take(20).forEachIndexed { i, e ->
                            if (i > 0) Hairline()
                            Column(Modifier.padding(16.dp)) {
                                T(e.request, Sift.type.body)
                                T("${dayLabel(e.time)} · ${clockTime(e.time)}", Sift.type.caption, c.muted)
                            }
                        }
                    }
                }
            } else {
                items(raw, key = { it.id }) { e ->
                    Group {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Dot(if (e.ok) c.accent else c.danger)
                                Spacer(Modifier.width(8.dp))
                                T("${dayLabel(e.time)} · ${clockTime(e.time)}", Sift.type.label, modifier = Modifier.weight(1f))
                                T(e.model.substringAfter('/'), Sift.type.caption, c.muted, maxLines = 1)
                            }
                            Spacer(Modifier.height(12.dp))
                            T("SENT", Sift.type.overline, c.muted)
                            Spacer(Modifier.height(4.dp))
                            T(e.request, Sift.type.mono.copy(fontSize = Sift.type.caption.fontSize, letterSpacing = Sift.type.caption.letterSpacing), c.text)
                            Spacer(Modifier.height(12.dp))
                            T(if (e.ok) "REPLY" else "ERROR", Sift.type.overline, c.muted)
                            Spacer(Modifier.height(4.dp))
                            T(e.response, Sift.type.mono.copy(fontSize = Sift.type.caption.fontSize, letterSpacing = Sift.type.caption.letterSpacing), c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SenderCard(g: Insights.SenderGroup) {
    val c = Sift.colors
    var open by remember { mutableStateOf(false) }
    val name = Insights.senderLabel(g.sender)
    val failed = g.items.count { !it.ok }
    Group {
        Row(
            Modifier.fillMaxWidth().press(scale = 0.99f) { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(name, c.muted, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(name, Sift.type.label, maxLines = 1)
                T(
                    "${n(g.items.size)} message${if (g.items.size == 1) "" else "s"} · last ${dayLabel(g.lastTime).lowercase()}" +
                        if (failed > 0) " · $failed failed" else "",
                    Sift.type.caption, c.muted, maxLines = 1,
                )
            }
            Icon(Icons.Chevron, c.faint, 16.dp, Modifier.then(if (open) Modifier.padding(0.dp) else Modifier))
        }
        if (open) {
            g.items.take(25).forEach { item ->
                Hairline(64.dp)
                Column(Modifier.padding(start = 64.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)) {
                    T(item.text, Sift.type.caption, c.text, maxLines = 4)
                    Spacer(Modifier.height(4.dp))
                    T(
                        listOfNotNull(if (item.ok) item.result ?: "No answer" else "Request failed", "${dayLabel(item.time)} ${clockTime(item.time)}").joinToString(" · "),
                        Sift.type.caption, if (item.ok) c.muted else c.danger,
                    )
                }
            }
            if (g.items.size > 25) T("…and ${g.items.size - 25} more", Sift.type.caption, c.faint, Modifier.padding(start = 64.dp, bottom = 12.dp))
        }
    }
}

@Composable
fun AiUsageScreen(vm: AppViewModel) {
    val c = Sift.colors
    val u by vm.usage.collectAsStateWithLifecycle()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp + LocalActivityInset.current
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Header(vm, "AI usage")
        val usage = u ?: return@Column
        LazyColumn(
            Modifier.fadingEdges(list), state = list,
            contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Big("Requests this month", n(usage.requests), "${n(usage.todayRequests)} today", Modifier.weight(1f))
                    Big("Tokens", compact(usage.promptTokens + usage.completionTokens), "${compact(usage.promptTokens)} in · ${compact(usage.completionTokens)} out", Modifier.weight(1f))
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
                    T("REQUESTS, LAST 30 DAYS", Sift.type.overline, c.muted)
                    Spacer(Modifier.height(16.dp))
                    val max = usage.perDay.maxOrNull()?.takeIf { it > 0 } ?: 1
                    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                        val slot = size.width / usage.perDay.size
                        val bar = slot * 0.62f
                        usage.perDay.forEachIndexed { i, v ->
                            val x = i * slot + (slot - bar) / 2
                            if (v == 0) drawRoundRect(c.line, Offset(x, size.height - 2.dp.toPx()), Size(bar, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                            else {
                                val h = (v.toFloat() / max * (size.height - 4.dp.toPx())).coerceAtLeast(3.dp.toPx())
                                drawRoundRect(c.accent, Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 2.5f))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row {
                        T("30 days ago", Sift.type.caption, c.faint, Modifier.weight(1f))
                        T("today · peak $max", Sift.type.caption, c.faint)
                    }
                }
            }
            item {
                SectionLabel("This month", Modifier.padding(top = 8.dp))
                Group {
                    Line("Messages sorted by AI", n(usage.sorted))
                    Hairline()
                    Line("Answered from cache (no request)", n(usage.cacheHits))
                    Hairline()
                    Line("Bill dates read", n(usage.billsRead))
                    Hairline()
                    Line("Rules drafted", n(usage.rulesDrafted))
                    Hairline()
                    Line("Failed requests", n(usage.errors), if (usage.errors > 0) c.danger else c.text)
                }
            }
        }
    }
}

private fun compact(v: Int) = when {
    v >= 1_000_000 -> "%.1fM".format(v / 1_000_000.0)
    v >= 1_000 -> "%.1fk".format(v / 1_000.0)
    else -> v.toString()
}.replace(".0", "")

@Composable
private fun Big(label: String, value: String, sub: String, modifier: Modifier) {
    val c = Sift.colors
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        T(label.uppercase(), Sift.type.overline, c.muted, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        T(value, Sift.type.title)
        Spacer(Modifier.height(2.dp))
        T(sub, Sift.type.caption, c.muted, maxLines = 1)
    }
}

@Composable
private fun Line(label: String, value: String, color: androidx.compose.ui.graphics.Color = Sift.colors.text) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, Sift.type.label, modifier = Modifier.weight(1f))
        T(value, Sift.type.bodyStrong, color)
    }
}
