package com.haloapps.reco.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.haloapps.reco.data.MediaItem
import com.haloapps.reco.data.Message
import com.haloapps.reco.ui.RecoViewModel
import java.io.File

/* ----------------------------- Chats ----------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(vm: RecoViewModel, onOpen: (String, String) -> Unit) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    val query = remember { mutableStateOf("") }
    val results by vm.searchResults.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Reco", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { searching = !searching; if (!searching) { query.value = ""; vm.setQuery("") } }) {
                        Icon(Icons.Filled.Search, "Search")
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (searching) {
                OutlinedTextField(
                    value = query.value,
                    onValueChange = { query.value = it; vm.setQuery(it) },
                    placeholder = { Text("Search messages") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (query.value.isNotBlank()) {
                    MessageList(results, showChat = true, onOpen = onOpen)
                    return@Column
                }
            }

            if (chats.isEmpty()) {
                EmptyState(
                    "No messages yet",
                    "Turn on notification access in More, then keep Reco installed. New WhatsApp messages will appear here, and ones the sender deletes stay saved.",
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(chats, key = { it.app + "|" + it.chat }) { c ->
                        ListItem(
                            headlineContent = { Text(c.chat, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(c.lastText ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(formatTime(c.lastAt), style = MaterialTheme.typography.labelSmall)
                                    if (c.deletedCount > 0) {
                                        Spacer(Modifier.height(4.dp))
                                        Pill("${c.deletedCount} deleted", MaterialTheme.colorScheme.error)
                                    }
                                }
                            },
                            leadingContent = { Avatar(c.chat) },
                            modifier = Modifier.clickable { onOpen(c.app, c.chat) },
                        )
                        HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
    }
}

/* ----------------------------- Chat detail ----------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(vm: RecoViewModel, app: String, chat: String, onBack: () -> Unit) {
    val messages by vm.messagesIn(app, chat).collectAsState(initial = emptyList())
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(chat, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(app, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        if (messages.isEmpty()) {
            Box(Modifier.padding(pad)) { EmptyState("No messages", "Nothing saved for this chat yet.") }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            var lastDay = ""
            items(messages, key = { it.id }) { m ->
                val day = formatDay(m.sentAt)
                if (day != lastDay) {
                    lastDay = day
                    DayChip(day)
                }
                Bubble(m)
            }
        }
    }
}

@Composable
private fun Bubble(m: Message) {
    val deleted = m.deleted
    val bg = if (deleted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
    Column(Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier.widthIn(max = 320.dp),
            colors = CardDefaults.cardColors(containerColor = bg),
            shape = RoundedCornerShape(14.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (m.isGroup && !m.sender.isNullOrEmpty()) {
                    Text(m.sender, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                Text(m.text, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatTime(m.sentAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                    if (deleted) {
                        Spacer(Modifier.size(8.dp))
                        Text("Deleted by sender", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/* ----------------------------- Deleted ----------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeletedScreen(vm: RecoViewModel, onOpen: (String, String) -> Unit) {
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("Deleted messages", fontWeight = FontWeight.Bold) }) }) { pad ->
        Box(Modifier.padding(pad)) {
            if (deleted.isEmpty()) {
                EmptyState("Nothing deleted yet", "When someone deletes a message Reco already saved, it shows up here with the original text.")
            } else {
                MessageList(deleted, showChat = true, highlightDeleted = true, onOpen = onOpen)
            }
        }
    }
}

@Composable
private fun MessageList(
    items: List<Message>,
    showChat: Boolean,
    highlightDeleted: Boolean = false,
    onOpen: (String, String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(items, key = { it.id }) { m ->
            ListItem(
                overlineContent = if (showChat) {
                    { Text("${m.chat}${if (m.isGroup && !m.sender.isNullOrEmpty()) " · ${m.sender}" else ""}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } else null,
                headlineContent = { Text(m.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(formatWhen(if (m.deleted && m.deletedAt != null) m.sentAt else m.sentAt)) },
                trailingContent = if (highlightDeleted || m.deleted) {
                    { Pill("deleted", MaterialTheme.colorScheme.error) }
                } else null,
                colors = if ((highlightDeleted || m.deleted))
                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
                else ListItemDefaults.colors(),
                modifier = Modifier.clickable { onOpen(m.app, m.chat) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

/* ----------------------------- Media ----------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaScreen(vm: RecoViewModel) {
    val media by vm.media.collectAsStateWithLifecycle()
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("Saved media", fontWeight = FontWeight.Bold) }) }) { pad ->
        Box(Modifier.padding(pad)) {
            if (media.isEmpty()) {
                EmptyState("No media yet", "Grant All files access in More. Reco then keeps a copy of WhatsApp photos, videos and voice notes, so they stay even if the sender deletes them.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    contentPadding = PaddingValues(6.dp),
                ) {
                    items(media, key = { it.id }) { item -> MediaCell(item) }
                }
            }
        }
    }
}

@Composable
private fun MediaCell(item: MediaItem) {
    Box(Modifier.padding(3.dp)) {
        Card(shape = RoundedCornerShape(10.dp)) {
            Box(Modifier.size(110.dp)) {
                when (item.kind) {
                    "image", "video", "gif", "sticker" -> AsyncImage(
                        model = File(item.savedPath),
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
                        Text(item.kind.uppercase(), style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (item.originalGone) {
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                        Pill("deleted", MaterialTheme.colorScheme.error)
                    }
                }
                if (item.kind == "video") {
                    Box(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50)).padding(6.dp)) {
                        Text("▶", color = Color.White)
                    }
                }
            }
        }
    }
}

/* ----------------------------- Small pieces ----------------------------- */

@Composable
private fun Pill(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
private fun DayChip(day: String) {
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(50)) {
            Text(day, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
    }
}

@Composable
private fun Avatar(name: String) {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50)),
        Alignment.Center,
    ) {
        Text(letter, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
    }
}
