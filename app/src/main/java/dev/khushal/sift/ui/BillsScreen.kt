package dev.khushal.sift.ui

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.Screen
import dev.khushal.sift.data.AlertStatus

@Composable
fun BillsScreen(vm: AppViewModel) {
    val c = Sift.colors
    val bills by vm.allBills.collectAsStateWithLifecycle()
    val pendingAi by vm.pendingBills.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val open = bills.filter { it.status == AlertStatus.OPEN }
    val closed = bills.filter { it.status != AlertStatus.OPEN }.sortedByDescending { it.dueDay }.take(20)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp + LocalActivityInset.current
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        TopBar {
            LargeTitle("Bills", if (open.isEmpty()) "Nothing due" else "${open.size} open")
            Spacer(Modifier.height(Space.gap))
        }
        LazyColumn(
            Modifier.fadingEdges(list), state = list,
            contentPadding = PaddingValues(start = Space.gutter, end = Space.gutter, top = 16.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item {
                SectionLabel("Open · ${open.size}")
                Group {
                    if (open.isEmpty()) T("Nothing due. Bills from your messages will show up here.", Sift.type.body, c.muted, Modifier.padding(16.dp))
                    open.forEachIndexed { i, a ->
                        if (i > 0) Hairline(64.dp)
                        BillRow(
                            a, onOpen = { vm.open(Screen.Thread(a.threadKey)) }, onPaid = { vm.setBill(a, AlertStatus.DONE) },
                            onLongClick = { vm.sheet = dev.khushal.sift.SheetState.BillActions(a) },
                            domain = senders[a.threadKey]?.domain,
                            trailing = { IconButton(Icons.Close, { vm.sheet = dev.khushal.sift.SheetState.BillActions(a) }, filled = false, tint = c.faint) },
                        )
                    }
                }
                if (pendingAi > 0) T("$pendingAi more being checked by AI", Sift.type.caption, c.muted, Modifier.padding(start = 4.dp, top = 8.dp))
            }
            if (closed.isNotEmpty()) item {
                SectionLabel("Recently closed")
                Group {
                    closed.forEachIndexed { i, a ->
                        if (i > 0) Hairline(64.dp)
                        Box {
                            BillRow(a, onOpen = { vm.open(Screen.Thread(a.threadKey)) }, onPaid = null, trailing = {
                                Spacer(Modifier.width(8.dp))
                                T("Reopen", Sift.type.caption, c.muted, Modifier.press(shape = androidx.compose.foundation.shape.CircleShape) { vm.setBill(a, AlertStatus.OPEN) }.padding(8.dp))
                            })
                        }
                    }
                }
            }
        }
    }
}
