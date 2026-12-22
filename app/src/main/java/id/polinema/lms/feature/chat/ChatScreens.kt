package id.polinema.lms.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.model.ChatMessage
import id.polinema.lms.core.ui.components.BackTopBar
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.StatusBadgeRaw
import id.polinema.lms.core.ui.components.SyncErrorCard
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenThread: (Long, String) -> Unit,
) {
    val state by viewModel.listState.collectAsState()
    val colors = PolinemaTheme.colors

    LaunchedEffect(Unit) {
        viewModel.loadConversations()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        BackTopBar(title = "Pesan Moodle", onBack = onBack)

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        PullToRefreshBox(isRefreshing = false, onRefresh = viewModel::loadConversations, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                state.errorMessage?.let { msg -> item(key = "error") { SyncErrorCard(msg, onRetry = viewModel::loadConversations) } }

                if (!state.isLoading && state.conversations.isEmpty() && state.errorMessage == null) {
                    item {
                        Surface(
                            shape = CardShape,
                            color = colors.surfaceCard,
                modifier = Modifier.warmShadow(),
            ) {
                            Text(
                                text = "Belum ada percakapan Moodle.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                }

                items(state.conversations, key = { it.id }) { conv ->
                    ConversationRow(conv, onClick = { onOpenThread(conv.id, conv.name) })
                }
                if (state.canLoadMore) {
                    item(key = "more") {
                        TextButton(
                            onClick = viewModel::loadMoreConversations,
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) { Text("Muat percakapan lama") }
                    }
                }
            }
        }
    }
}

private fun titleCase(raw: String): String =
    if (raw.any { it.isLowerCase() }) raw
    else raw.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

@Composable
private fun ConversationRow(conv: id.polinema.lms.core.model.ChatConversation, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    val isSelf = conv.type == id.polinema.lms.core.model.ChatConversationType.SELF
    val name = titleCase(conv.name)
    val unread = conv.unreadCount > 0
    WarmCard(onClick = onClick, contentPadding = Dp4(14.dp, 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (isSelf) colors.draftAmberBg else colors.primarySoftBg),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelf) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, tint = colors.draftAmberFg)
                } else {
                    Text(
                        name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primarySoftFg,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    conv.lastMessage?.let { m ->
                        Text(
                            ChatTime.listLabel(m.timeCreated),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                            color = if (unread) colors.primaryBlue else colors.textSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conv.lastMessage?.textPlain?.takeIf(String::isNotBlank)
                            ?: if (isSelf) "Catatan untuk dirimu sendiri" else "Belum ada pesan",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (unread) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (unread) {
                        Spacer(Modifier.width(8.dp))
                        StatusBadgeRaw(text = conv.unreadCount.toString(), bg = colors.primaryBlue, fg = colors.onPrimaryBlue)
                    }
                }
            }
        }
    }
}

@Composable
fun ChatThreadScreen(
    convId: Long,
    title: String,
    viewModel: ChatViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.threadState.collectAsState()
    val colors = PolinemaTheme.colors

    LaunchedEffect(convId) {
        viewModel.loadThread(convId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground)
            .imePadding(),
    ) {
        BackTopBar(title = title, onBack = onBack) {
            IconButton(
                onClick = { viewModel.loadThread(convId) },
                enabled = !state.isLoading,
                modifier = Modifier.defaultMinSize(48.dp, 48.dp),
            ) { Icon(Icons.Outlined.Refresh, contentDescription = "Muat ulang percakapan", tint = colors.textSecondary) }
        }

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        state.errorMessage?.let { err ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { SyncErrorCard(err, onRetry = { viewModel.loadThread(convId) }) }
        }

        // Daftar dibalik supaya percakapan terbuka di pesan terbaru dan tetap di sana saat keyboard muncul.
        val newestFirst = remember(state.messages) { state.messages.asReversed() }
        val listState = rememberLazyListState()
        val newest = newestFirst.firstOrNull()
        LaunchedEffect(newest?.id) {
            val isMine = newest != null && newest.userIdFrom == state.currentUserId
            // Jangan tarik pengguna yang sedang membaca pesan lama, kecuali ia sendiri yang mengirim.
            if (isMine || listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
        }
        val isGroup = remember(state.messages) { state.messages.mapTo(HashSet()) { it.userIdFrom }.size > 2 }
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(newestFirst, key = { _, msg -> msg.id }) { index, msg ->
                val isMine = msg.userIdFrom == state.currentUserId && state.currentUserId > 0L
                val older = newestFirst.getOrNull(index + 1)
                Column {
                    val day = ChatTime.dayLabel(msg.timeCreated)
                    if (older == null || ChatTime.dayLabel(older.timeCreated) != day) DaySeparator(day)
                    MessageBubble(
                        msg = msg,
                        isMine = isMine,
                        senderName = msg.senderName?.takeIf { isGroup && !isMine && older?.userIdFrom != msg.userIdFrom }?.let(::titleCase),
                    )
                }
            }
            if (state.canLoadOlder) {
                item(key = "older") {
                    TextButton(
                        onClick = viewModel::loadOlderMessages,
                        enabled = !state.isLoadingOlder,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    ) { Text(if (state.isLoadingOlder) "Memuat…" else "Muat pesan lama") }
                }
            }
        }
        Surface(color = colors.ground) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.draftText,
                    onValueChange = viewModel::updateDraft,
                    placeholder = { Text("Tulis pesan...") },
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { viewModel.sendDraft(convId) },
                    enabled = state.draftText.isNotBlank() && !state.isSending,
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Kirim pesan",
                        tint = colors.primaryBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun DaySeparator(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        color = PolinemaTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
    )
}

@Composable
private fun MessageBubble(msg: ChatMessage, isMine: Boolean, senderName: String?) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = CardShape,
            color = if (isMine) colors.primarySoftBg else colors.surfaceCard,
            modifier = Modifier.widthIn(max = 290.dp).warmShadow(),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                if (senderName != null) {
                    Text(senderName, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
                Text(
                    text = msg.textPlain,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isMine) colors.primarySoftFg else colors.textPrimary,
                )
                Text(
                    ChatTime.clock(msg.timeCreated),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                    color = if (isMine) colors.primarySoftFg else colors.textSecondary,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
