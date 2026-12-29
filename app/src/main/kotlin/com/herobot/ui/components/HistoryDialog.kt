package com.herobot.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.herobot.data.local.ConversationMessageEntity
import com.herobot.data.local.ConversationSessionSummary
import com.herobot.data.local.CrossSessionMessageRow
import com.herobot.model.ChatMessage
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryDialog(
    sessions: List<ConversationSessionSummary>,
    totalMessageCount: Int,
    activeSessionId: String?,
    searchQuery: String,
    searchResults: List<CrossSessionMessageRow>,
    isSearching: Boolean,
    previewSessionId: String?,
    previewSessionTitle: String?,
    previewMessages: List<ConversationMessageEntity>,
    isLoadingPreview: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onPreviewSession: (String) -> Unit,
    onClosePreview: () -> Unit,
    onSelectSession: (String) -> Unit,
    onNewChat: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val dateFormatter = remember {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    }
    val timeFormatter = remember {
        DateFormat.getTimeInstance(DateFormat.SHORT)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
                .testTag("history_dialog_surface")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(16.dp)
            ) {
                if (previewSessionId != null) {
                    TranscriptPreviewContent(
                        sessionId = previewSessionId,
                        sessionTitle = previewSessionTitle ?: "Room Transcript",
                        isPrimaryCloud = previewSessionId.startsWith("primary_"),
                        isActive = previewSessionId == activeSessionId,
                        messages = previewMessages,
                        isLoading = isLoadingPreview,
                        timeFormatter = timeFormatter,
                        onBack = onClosePreview,
                        onOpenInChat = {
                            onSelectSession(previewSessionId)
                            onDismiss()
                        },
                        onClose = onDismiss
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Saved Rooms",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "${sessions.size} room${if (sessions.size == 1) "" else "s"} • $totalMessageCount stored message${if (totalMessageCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("history_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close history"
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search messages, rooms, or models…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search"
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            onNewChat()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_chat_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Conversation Room")
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (searchQuery.isNotBlank()) {
                        SearchResultsList(
                            query = searchQuery,
                            results = searchResults,
                            isSearching = isSearching,
                            dateFormatter = dateFormatter,
                            onPreviewSession = onPreviewSession,
                            onOpenSession = { id ->
                                onSelectSession(id)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (sessions.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No saved rooms yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("history_sessions_list")
                        ) {
                            items(
                                items = sessions,
                                key = { it.session.id }
                            ) { summary ->
                                val isActive = summary.session.id == activeSessionId
                                val isPrimaryCloud = summary.session.id.startsWith("primary_")
                                val formattedTime = remember(summary.session.updatedAtMillis) {
                                    dateFormatter.format(Date(summary.session.updatedAtMillis))
                                }
                                SessionRoomCard(
                                    summary = summary,
                                    isActive = isActive,
                                    isPrimaryCloud = isPrimaryCloud,
                                    formattedTime = formattedTime,
                                    onOpenRoom = {
                                        onSelectSession(summary.session.id)
                                        onDismiss()
                                    },
                                    onViewTranscript = {
                                        onPreviewSession(summary.session.id)
                                    },
                                    onDelete = {
                                        onDeleteSession(summary.session.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionRoomCard(
    summary: ConversationSessionSummary,
    isActive: Boolean,
    isPrimaryCloud: Boolean,
    formattedTime: String,
    onOpenRoom: () -> Unit,
    onViewTranscript: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (isActive) {
            BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenRoom)
            .testTag("history_session_item_${summary.session.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = summary.session.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isPrimaryCloud) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (isPrimaryCloud) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.Smartphone
                            },
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = if (isPrimaryCloud) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isPrimaryCloud) "Cloud Synced" else "Local Room",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPrimaryCloud) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                }
            }

            if (!summary.lastPreview.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = summary.lastPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            val meta = buildString {
                if (isActive) append("Active • ")
                append("${summary.messageCount} msg")
                if (summary.messageCount != 1) append('s')
                summary.session.lastModelId?.let { append(" • ").append(it) }
                append(" • ").append(formattedTime)
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onViewTranscript,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preview_session_${summary.session.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("View Transcript")
                }
                TextButton(
                    onClick = onOpenRoom,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_session_${summary.session.id}")
                ) {
                    Text(if (isActive) "Reload" else "Open")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_session_${summary.session.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete conversation ${summary.session.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultsList(
    query: String,
    results: List<CrossSessionMessageRow>,
    isSearching: Boolean,
    dateFormatter: DateFormat,
    onPreviewSession: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (isSearching) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.fillMaxWidth()
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp))
        }
        return
    }
    if (results.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.fillMaxWidth()
        ) {
            Text(
                text = "No messages matched \"$query\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("history_search_results")
    ) {
        items(
            items = results,
            key = { "${it.sessionId}_${it.clientTimestampMillis}_${it.text.hashCode()}" }
        ) { row ->
            val isUser = row.senderType == ChatMessage.Type.USER.name
            val ts = remember(row.clientTimestampMillis) {
                dateFormatter.format(Date(row.clientTimestampMillis))
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPreviewSession(row.sessionId) }
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = row.sessionTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isUser) "You" else "Assistant",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = row.text,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = ts,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            TextButton(
                                onClick = { onPreviewSession(row.sessionId) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Transcript")
                            }
                            TextButton(
                                onClick = { onOpenSession(row.sessionId) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Open")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscriptPreviewContent(
    sessionId: String,
    sessionTitle: String,
    isPrimaryCloud: Boolean,
    isActive: Boolean,
    messages: List<ConversationMessageEntity>,
    isLoading: Boolean,
    timeFormatter: DateFormat,
    onBack: () -> Unit,
    onOpenInChat: () -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("transcript_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to rooms"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sessionTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${if (isPrimaryCloud) "Cloud Synced" else "Local Room"} • ${messages.size} messages",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close"
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        when {
            isLoading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    CircularProgressIndicator()
                }
            }
            messages.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    Text(
                        text = "This room has no saved messages yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("transcript_messages_list")
                ) {
                    items(
                        items = messages,
                        key = { it.id }
                    ) { msg ->
                        val isUser = msg.senderType == ChatMessage.Type.USER.name
                        val ts = remember(msg.clientTimestampMillis) {
                            timeFormatter.format(Date(msg.clientTimestampMillis))
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isUser) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val speakerLabel = buildString {
                                        if (isUser) {
                                            append("You")
                                        } else {
                                            append(msg.roleTitle?.takeIf { it.isNotBlank() } ?: "HeroBot")
                                            msg.modelId?.takeIf { it.isNotBlank() }?.let {
                                                append(" (").append(it).append(')')
                                            }
                                        }
                                    }
                                    Text(
                                        text = speakerLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isUser) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = ts,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f)
            ) {
                Text("All Rooms")
            }
            Button(
                onClick = onOpenInChat,
                modifier = Modifier
                    .weight(1f)
                    .testTag("transcript_open_room_button_$sessionId")
            ) {
                Text(if (isActive) "Reload in Chat" else "Open in Chat")
            }
        }
    }
}
