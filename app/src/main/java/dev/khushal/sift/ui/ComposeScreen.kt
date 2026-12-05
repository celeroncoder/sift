package dev.khushal.sift.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.khushal.sift.AppViewModel
import dev.khushal.sift.classify.Senders
import kotlinx.coroutines.delay

/** New message: type a number or search contacts, then the conversation opens with the composer. */
@Composable
fun ComposeScreen(vm: AppViewModel) {
    val c = Sift.colors
    var query by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<dev.khushal.sift.ingest.Contacts.Match>()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { delay(120); matches = vm.searchContacts(query) }
    val digits = query.filter { it.isDigit() || it == '+' }
    val looksLikeNumber = digits.count(Char::isDigit) >= 6 && query.none(Char::isLetter)
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        TopBar {
            ScreenHeader("New message", onBack = { vm.back() })
            Field(
                query, { query = it }, "Name or phone number",
                Modifier.padding(start = Space.gutter, end = Space.gutter, bottom = 12.dp).focusRequester(focus),
                leading = Icons.Search,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
            )
        }
        // Scrolling the results puts the keyboard away.
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) keyboard?.hide() }
        LazyColumn(Modifier.fadingEdges(list), state = list, contentPadding = PaddingValues(vertical = 8.dp)) {
            if (looksLikeNumber) item {
                ContactRow(Senders.formatPhone(digits.filter(Char::isDigit), digits.startsWith("+")), "Send to this number") { vm.startConversation(digits) }
            }
            items(matches, key = { it.name + it.number }) { m ->
                ContactRow(m.name, Senders.displayName(m.number)) { vm.startConversation(m.number) }
            }
            if (matches.isEmpty() && !looksLikeNumber && query.isNotBlank()) item {
                T("No contacts match. Type a full number to text it.", Sift.type.caption, c.muted, Modifier.padding(horizontal = Space.gutter, vertical = 16.dp))
            }
        }
    }
}

@Composable
private fun ContactRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().press(scale = 0.99f, onClick = onClick).padding(horizontal = Space.gutter, vertical = Space.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(title, Sift.colors.muted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, Sift.type.label, maxLines = 1)
            T(subtitle, Sift.type.caption, Sift.colors.muted, maxLines = 1)
        }
    }
}
