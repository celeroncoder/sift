package dev.khushal.sift.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.SheetState
import dev.khushal.sift.classify.SenderId
import dev.khushal.sift.classify.Senders
import dev.khushal.sift.classify.Source
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.SendStatus
import dev.khushal.sift.data.TagEntity
import kotlinx.coroutines.delay

private sealed interface Row_ {
    data class Day(val label: String, val key: String) : Row_
    data class Msg(val m: MessageEntity) : Row_
}

@Composable
fun ThreadScreen(vm: AppViewModel, key: String, startAddress: String? = null) {
    val c = Sift.colors
    val messages by remember(key) { vm.thread(key) }.collectAsStateWithLifecycle(emptyList())
    val tags by vm.tags.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val tagsById = remember(tags) { tags.associateBy { it.id } }
    val name = senders[key]?.displayName ?: messages.lastOrNull()?.address ?: startAddress?.let { Senders.displayName(it) } ?: ""
    val address = messages.lastOrNull { it.inbound }?.address ?: messages.lastOrNull()?.address ?: startAddress
    val latestTag = messages.lastOrNull { it.inbound }?.tagId?.let(tagsById::get)
    val context = LocalContext.current

    LaunchedEffect(key, messages.size) { vm.markRead(key) }

    // Newest at the bottom; the list is reversed so it opens scrolled to the latest message.
    val rows = remember(messages) {
        val out = ArrayList<Row_>()
        var lastDay = ""
        for (m in messages) {
            val d = dayLabel(m.date)
            if (d != lastDay) { out += Row_.Day(d, "d${m.id}"); lastDay = d }
            out += Row_.Msg(m)
        }
        out.reversed()
    }

    Column(Modifier.fillMaxSize()) {
        TopBar {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Icons.Back, { vm.back() }, filled = false)
                Spacer(Modifier.width(4.dp))
                SenderAvatar(name, latestTag?.let { Color(it.color) } ?: c.muted, address ?: key, senders[key]?.domain, 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(name, Sift.type.heading, maxLines = 1)
                    // Category as a quiet dot + name, then the raw address when it adds something
                    // (a contact's number, or a DLT header like VM-HDFCBK-S).
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        latestTag?.let { t ->
                            Dot(Color(t.color), 7.dp)
                            Spacer(Modifier.width(4.dp))
                            T(t.name, Sift.type.caption, c.muted, maxLines = 1)
                        }
                        if (address != null && (Senders.parse(address) !is SenderId.Phone || name != Senders.displayName(address))) {
                            T((if (latestTag != null) " · " else "") + address, Sift.type.caption, c.muted, maxLines = 1)
                        }
                    }
                }
                IconButton(Icons.Tag, { vm.sheet = SheetState.Retag(key, name, null, latestTag?.id) })
            }
        }

        val list = rememberLazyListState()
        // New messages (sent or received) are added at the bottom; follow them if you're already there.
        LaunchedEffect(messages.size) {
            if (list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().fadingEdges(list, reverse = true),
            state = list,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        ) {
            items(rows, key = { r -> if (r is Row_.Msg) r.m.id else (r as Row_.Day).key }) { r ->
                Box(Modifier.animateItem()) { when (r) {
                    is Row_.Day -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        T(r.label, Sift.type.caption, c.faint)
                    }
                    is Row_.Msg -> Bubble(
                        m = r.m,
                        tag = r.m.tagId?.let(tagsById::get),
                        threadTagId = latestTag?.id,
                        onLongPress = { vm.sheet = SheetState.Retag(key, name, r.m, r.m.tagId) },
                        onRetry = { vm.retrySend(r.m) },
                    )
                } }
            }
        }

        // Business sender IDs can't receive replies, so only people get a composer.
        val target = address ?: key.takeIf { it.startsWith("p:") }?.substringAfter(':')
        if (target != null && Senders.parse(target) is SenderId.Phone) {
            Composer(vm, target)
        } else {
            T(
                "This sender can't receive replies · hold a message to re-tag it", Sift.type.caption, c.faint,
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter, vertical = 12.dp).padding(bottom = LocalActivityInset.current),
            )
        }
    }
}

@Composable
private fun Bubble(m: MessageEntity, tag: TagEntity?, threadTagId: Long?, onLongPress: () -> Unit, onRetry: () -> Unit) {
    val c = Sift.colors
    val inbound = m.inbound
    val shape = if (inbound) RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp) else RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (inbound) Alignment.Start else Alignment.End) {
        Column(
            Modifier
                .widthIn(max = 310.dp)
                .press(scale = 0.98f, onLongClick = if (inbound) onLongPress else null, shape = shape) { if (m.status == SendStatus.FAILED) onRetry() }
                .clip(shape)
                .background(if (inbound) c.surface else c.accent)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            T(m.body, Sift.type.body, if (inbound) c.text else c.onAccent)
            if (inbound && m.otp != null) {
                Spacer(Modifier.height(8.dp))
                OtpChip(m.otp)
            }
            Spacer(Modifier.height(4.dp))
            // Footer: time, and the message's own category only when it differs from the conversation's.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.status == SendStatus.FAILED) {
                    Icon(Icons.Alert, c.onAccent, 13.dp)
                    Spacer(Modifier.width(4.dp))
                }
                T(
                    when (m.status) {
                        SendStatus.SENDING -> "Sending…"
                        SendStatus.FAILED -> "Not sent · tap to retry"
                        else -> clockTime(m.date)
                    },
                    Sift.type.caption,
                    when {
                        inbound -> c.faint
                        m.status == SendStatus.FAILED -> c.onAccent
                        else -> c.onAccent.copy(alpha = 0.55f)
                    },
                )
                if (inbound && tag != null && tag.id != threadTagId) {
                    T("  ·  ", Sift.type.caption, c.faint)
                    Dot(Color(tag.color), 6.dp)
                    Spacer(Modifier.width(4.dp))
                    T(tag.name, Sift.type.caption, c.muted)
                }
                if (inbound && m.source == Source.AI) {
                    T("  ·  ", Sift.type.caption, c.faint)
                    Icon(Icons.Chip, c.faint, 12.dp)
                }
            }
        }
    }
}

@Composable
private fun OtpChip(code: String) {
    val c = Sift.colors
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }
    Row(
        Modifier
            .press(shape = CircleShape) { copyOtp(context, code); copied = true }
            .clip(CircleShape)
            .background(c.bg.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(code, Sift.type.mono)
        Spacer(Modifier.width(8.dp))
        Icon(if (copied) Icons.Check else Icons.Copy, if (copied) c.accent else c.muted, 14.dp)
    }
}

fun copyOtp(context: Context, code: String) {
    val clip = ClipData.newPlainText("OTP", code)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** Write and send an SMS. Asks for the send permission the first time. */
@Composable
private fun Composer(vm: AppViewModel, address: String) {
    val c = Sift.colors
    var text by androidx.compose.runtime.saveable.rememberSaveable(address) { mutableStateOf("") }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        vm.onSendPermission(granted)
        if (granted && text.isNotBlank()) { vm.send(address, text); text = "" }
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) {
        vm.sendHint?.let { T(it, Sift.type.caption, c.danger, Modifier.padding(start = 8.dp, bottom = 6.dp)) }
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { Field(text, { text = it }, "Text message", Modifier.fillMaxWidth(), minLines = 1, multiline = true) }
            Spacer(Modifier.width(8.dp))
            val ready = text.isNotBlank()
            Box(
                Modifier.press(scale = 0.92f, enabled = ready, shape = CircleShape) {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    if (vm.canSend()) { vm.send(address, text); text = "" } else launcher.launch(android.Manifest.permission.SEND_SMS)
                }.size(48.dp).clip(CircleShape).background(if (ready) c.accent else glass()),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Send, if (ready) c.onAccent else c.faint, 20.dp) }
        }
    }
}

