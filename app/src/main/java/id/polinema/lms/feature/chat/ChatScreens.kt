package id.polinema.lms.feature.chat

import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.components.CardShape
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
        Surface(color = colors.ground) {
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
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.dangerBg) {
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
        }
    }
}

private fun titleCase(raw: String): String =
    if (raw.any { it.isLowerCase() }) raw
    else raw.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

private fun relativeTime(epochSec: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochSec <= 0L) return ""
    val zone = java.time.ZoneId.of("Asia/Jakarta")
    val t = java.time.Instant.ofEpochSecond(epochSec).atZone(zone)
    val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when (t.toLocalDate()) {
        today -> t.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        today.minusDays(1) -> "Kemarin"
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("id-ID")))
    }
}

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
                            relativeTime(m.timeCreated),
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
        Surface(color = colors.ground) {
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
                        shape = CardShape,
                        color = if (isMine) colors.primarySoftBg else colors.surfaceCard,
                        border = null,
                        modifier = Modifier.widthIn(max = 290.dp).warmShadow(),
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
