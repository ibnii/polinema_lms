package id.polinema.lms.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.components.StatusBadgeRaw
import id.polinema.lms.core.ui.theme.PolinemaTheme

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
        Surface(color = colors.surfaceCard) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
                Text("Pesan Moodle", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state.errorMessage != null) {
                item {
                    Surface(shape = RoundedCornerShape(10.dp), color = colors.dangerBg) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.dangerFg,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }
            }

            if (!state.isLoading && state.conversations.isEmpty() && state.errorMessage == null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.hairline),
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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onOpenThread(conv.id, conv.name) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(conv.name, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            conv.lastMessage?.textPlain?.takeIf(String::isNotBlank)?.let { preview ->
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (conv.unreadCount > 0) {
                            StatusBadgeRaw(
                                text = conv.unreadCount.toString(),
                                bg = colors.primarySoftBg,
                                fg = colors.primarySoftFg,
                            )
                        }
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
        Surface(color = colors.surfaceCard) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        state.errorMessage?.let { err ->
            Surface(color = colors.dangerBg) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.dangerFg,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.messages, key = { it.id }) { msg ->
                val isMine = msg.userIdFrom == state.currentUserId && state.currentUserId > 0L
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isMine) colors.primarySoftBg else colors.surfaceCard,
                        border = if (isMine) null else BorderStroke(1.dp, colors.hairline),
                        modifier = Modifier.widthIn(max = 290.dp),
                    ) {
                        Text(
                            text = msg.textPlain,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isMine) colors.primarySoftFg else colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = colors.hairline)
        Surface(color = colors.surfaceCard) {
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
