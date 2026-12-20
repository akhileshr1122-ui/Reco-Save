package com.haloapps.reco.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.haloapps.reco.data.ChatSummary
import com.haloapps.reco.data.MediaItem
import com.haloapps.reco.data.Message
import com.haloapps.reco.ui.RecoViewModel
import com.haloapps.reco.ui.theme.Reco
import com.haloapps.reco.util.Otp
import java.io.File

private const val GAP_MS = 15 * 60 * 1000L
private const val CODE_FRESH_MS = 30 * 60 * 1000L

/** Pinned at the top of Chats for 30 minutes after a code arrives. */
@Composable
private fun LatestCodeCard(m: Message, code: String, onOpen: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(Reco.Grouped).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("LATEST CODE · ${formatTime(m.sentAt)}", fontSize = 12.sp, color = Reco.Secondary, fontWeight = FontWeight.Medium)
            Text(code, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Reco.Label, letterSpacing = 3.sp)
            Text(m.chat, fontSize = 13.sp, color = Reco.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            if (copied) "Copied" else "Copy",
            color = Reco.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (copied) Reco.Green else Reco.Blue)
                .clickable { clipboard.setText(AnnotatedString(code)); copied = true }
                .padding(horizontal = 18.dp, vertical = 9.dp),
        )
    }
}

/* ----------------------------- Chats ----------------------------- */

@Composable
fun ChatsScreen(vm: RecoViewModel, onOpen: (String, String) -> Unit) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val latest by vm.latestIncoming.collectAsStateWithLifecycle()
    val latestCode = remember(latest) {
        val cutoff = System.currentTimeMillis() - CODE_FRESH_MS
        latest.asSequence().filter { it.sentAt >= cutoff }
            .mapNotNull { m -> Otp.find(m.text)?.let { m to it } }.firstOrNull()
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }

    val apps = remember(chats) { chats.map { it.app }.distinct() }
    val active = filter?.takeIf { it in apps }
    val shown = if (active == null) chats else chats.filter { it.app == active }

    LazyColumn(Modifier.fillMaxSize().background(Reco.White)) {
        item { LargeTitle("Reco") }
        item { SearchPill(query) { query = it; vm.setQuery(it) } }
        latestCode?.let { (m, code) -> item(key = "otp") { LatestCodeCard(m, code) { onOpen(m.app, m.chat) } } }

        if (query.isNotBlank()) {
            if (results.isEmpty()) item { EmptyState("No results", "Nothing saved matches \"${query.trim()}\".") }
            items(results, key = { "s" + it.id }) { m -> MessageRow(m, deletedView = false) { onOpen(m.app, m.chat) } }
            return@LazyColumn
        }

        if (apps.size > 1) item { AppFilter(apps, active) { filter = it } }

        if (shown.isEmpty()) {
            item {
                EmptyState(
                    "No messages yet",
                    "Turn on notification access in More. New messages from WhatsApp, SMS and your other chat apps will appear here, and ones the sender deletes stay saved.",
                )
            }
        }
        items(shown, key = { it.app + "|" + it.chat }) { c -> ChatRow(c) { onOpen(c.app, c.chat) } }
    }
}

@Composable
private fun ChatRow(c: ChatSummary, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
            Avatar(c.chat, c.pkg)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.chat, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Reco.Label,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(formatListTime(c.lastAt), fontSize = 15.sp, color = Reco.Secondary)
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0xFFC4C4C7),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        (when {
                            c.lastOutgoing -> "You: "
                            c.isGroup && !c.lastSender.isNullOrEmpty() -> "${c.lastSender}: "
                            else -> ""
                        }) + (c.lastText ?: ""),
                        fontSize = 15.sp, color = Reco.Secondary, lineHeight = 20.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (c.deletedCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        CountBadge("${c.deletedCount} deleted")
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
        }
        RowDivider(start = 80.dp)
    }
}

/* ----------------------------- Chat detail ----------------------------- */

@Composable
fun ChatDetailScreen(vm: RecoViewModel, app: String, chat: String, onBack: () -> Unit) {
    val messages by vm.messagesIn(app, chat).collectAsState(initial = emptyList())
    val chats by vm.chats.collectAsStateWithLifecycle()
    val pkg = chats.firstOrNull { it.app == app && it.chat == chat }?.pkg ?: messages.firstOrNull { it.pkg != null }?.pkg
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.size - 1)
    }

    Column(Modifier.fillMaxSize().background(Reco.White)) {
        // iMessage-style header: back on the left, avatar and name in the middle.
        Box(Modifier.fillMaxWidth().background(Color(0xFFF9F9F9)).padding(vertical = 6.dp)) {
            Row(
                Modifier.align(Alignment.CenterStart).clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBackIos, "Back", tint = Reco.Blue, modifier = Modifier.size(20.dp))
                Text("Chats", color = Reco.Blue, fontSize = 17.sp)
            }
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = 90.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(chat, pkg, size = 44.dp)
                Spacer(Modifier.height(3.dp))
                Text(chat, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Reco.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app, fontSize = 11.sp, color = Reco.Secondary)
            }
        }
        RowDivider()

        if (messages.isEmpty()) {
            EmptyState("No messages", "Nothing saved for this chat yet.")
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
        ) {
            items(messages.size, key = { messages[it].id }) { i ->
                val m = messages[i]
                val prev = messages.getOrNull(i - 1)
                val next = messages.getOrNull(i + 1)
                val separator = prev == null || m.sentAt - prev.sentAt >= GAP_MS || formatDay(prev.sentAt) != formatDay(m.sentAt)
                val nextBreaks = next == null || next.sentAt - m.sentAt >= GAP_MS ||
                    formatDay(next.sentAt) != formatDay(m.sentAt) || next.sender != m.sender || next.outgoing != m.outgoing
                val firstInRun = separator || prev?.sender != m.sender || prev?.outgoing != m.outgoing
                Column(Modifier.fillMaxWidth()) {
                    if (separator) {
                        Text(
                            formatSeparator(m.sentAt), fontSize = 11.sp, color = Reco.Secondary, fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
                        )
                    } else if (firstInRun) {
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Spacer(Modifier.height(2.dp))
                    }
                    if (firstInRun && m.isGroup && !m.outgoing && !m.sender.isNullOrEmpty()) {
                        Text(
                            m.sender, fontSize = 12.sp, color = Reco.Secondary,
                            modifier = Modifier.padding(start = 14.dp, bottom = 2.dp),
                        )
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
                        Bubble(m, tail = nextBreaks)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: Message, tail: Boolean) {
    var showOriginal by remember { mutableStateOf(false) }
    val out = m.outgoing
    val shape = if (out) RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = if (tail) 4.dp else 18.dp)
    else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = if (tail) 4.dp else 18.dp)
    val code = remember(m.text, out) { if (out) null else Otp.find(m.text) }
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Column(horizontalAlignment = if (out) Alignment.End else Alignment.Start) {
        Box(
            Modifier.widthIn(max = 290.dp).clip(shape)
                .background(if (m.deleted) Reco.DeletedBubble else if (out) Reco.Blue else Reco.Bubble)
                .then(if (m.deleted) Modifier.border(1.dp, Reco.Red.copy(alpha = 0.35f), shape) else Modifier)
                .padding(horizontal = 13.dp, vertical = 8.dp),
        ) {
            Text(m.text, fontSize = 17.sp, color = if (out && !m.deleted) Reco.White else Reco.Label, lineHeight = 22.sp)
        }
        if (code != null) {
            Text(
                if (copied) "Copied $code" else "Copy code $code",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (copied) Reco.Green else Reco.Blue,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp).clip(RoundedCornerShape(50)).background(Reco.Grouped)
                    .clickable { clipboard.setText(AnnotatedString(code)); copied = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        if (m.deleted) {
            Text(
                "Deleted by sender" + (m.deletedAt?.let { " · ${formatTime(it)}" } ?: ""),
                fontSize = 11.sp, color = Reco.Red, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 14.dp, top = 3.dp),
            )
        }
        if (m.edited) {
            Text(
                if (showOriginal && m.originalText != null) "Edited · was: ${m.originalText}" else "Edited · tap to see original",
                fontSize = 11.sp, color = Reco.Secondary,
                modifier = Modifier.padding(start = 14.dp, top = 3.dp).clickable { showOriginal = !showOriginal },
            )
        }
    }
}

/* ----------------------------- Deleted ----------------------------- */

@Composable
fun DeletedScreen(vm: RecoViewModel, onOpen: (String, String) -> Unit) {
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().background(Reco.White)) {
        item { LargeTitle("Deleted", "Messages removed after Reco saved them") }
        if (deleted.isEmpty()) {
            item { EmptyState("Nothing deleted yet", "When someone deletes a message Reco already saved, it shows up here with the original text.") }
        }
        items(deleted, key = { it.id }) { m -> MessageRow(m, deletedView = true) { onOpen(m.app, m.chat) } }
    }
}

/** A single message with its chat, used for Deleted and search results. */
@Composable
private fun MessageRow(m: Message, deletedView: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
            Avatar(m.chat, m.pkg, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        m.chat + if (m.isGroup && !m.sender.isNullOrEmpty()) " · ${m.sender}" else "",
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Reco.Label,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(formatListTime(if (deletedView) m.deletedAt ?: m.sentAt else m.sentAt), fontSize = 13.sp, color = Reco.Secondary)
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (m.deleted) Reco.DeletedBubble else Reco.Bubble)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(m.text, fontSize = 16.sp, color = Reco.Label, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    "${m.app} · sent ${formatWhen(m.sentAt)}" + if (m.deleted) " · deleted" else "",
                    fontSize = 12.sp, color = if (m.deleted) Reco.Red else Reco.Secondary,
                )
            }
        }
        RowDivider(start = 72.dp)
    }
}

/* ----------------------------- Media ----------------------------- */

@Composable
fun MediaScreen(vm: RecoViewModel) {
    val media by vm.media.collectAsStateWithLifecycle()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize().background(Reco.White),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { LargeTitle("Media", "Copies of WhatsApp photos, videos and voice notes") }
        if (media.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("No media yet", "Turn on All files access in More. Reco then keeps a copy of WhatsApp photos, videos and voice notes, so they stay even if the sender deletes them.")
            }
        }
        items(media, key = { it.id }) { item -> MediaCell(item) }
    }
}

@Composable
private fun MediaCell(item: MediaItem) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Reco.Grouped)) {
        when (item.kind) {
            "image", "video", "gif", "sticker" -> AsyncImage(
                model = File(item.savedPath),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Text(
                item.kind.replaceFirstChar { it.uppercase() }, fontSize = 13.sp, color = Reco.Secondary,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (item.kind == "video") {
            Box(
                Modifier.align(Alignment.Center).size(36.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape),
                Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        }
        if (item.originalGone) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) { CountBadge("Deleted") }
        }
    }
}
