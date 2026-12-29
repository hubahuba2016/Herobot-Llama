package com.herobot.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.herobot.ai.ConversationStyle
import com.herobot.data.local.ManagedModelEntity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoundtableDialog(
    models: List<ManagedModelEntity>,
    isRoundtableModeEnabled: Boolean,
    style: ConversationStyle,
    rounds: Int,
    includeConsensus: Boolean,
    onToggleRoundtableMode: (Boolean) -> Unit,
    onSelectStyle: (ConversationStyle) -> Unit,
    onSelectRounds: (Int) -> Unit,
    onToggleConsensus: (Boolean) -> Unit,
    onToggleParticipant: (String, Boolean) -> Unit,
    onStartConversation: (String) -> Unit,
    onOpenModelManager: () -> Unit,
    onDismiss: () -> Unit
) {
    var topicInput by remember { mutableStateOf("") }
    val enabledModels = remember(models) { models.filter { it.enabled } }
    val selectedParticipants = remember(enabledModels) { enabledModels.filter { it.inRoundtable } }
    val canStart = selectedParticipants.size >= 2

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .testTag("roundtable_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Model Conversation",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Let models react to, debate, and synthesize each other's replies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close roundtable setup"
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use Multi-Model Mode for Chat Input",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Every message you send triggers the selected models.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isRoundtableModeEnabled,
                            onCheckedChange = onToggleRoundtableMode,
                            modifier = Modifier.testTag("roundtable_mode_switch")
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Conversation Style",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ConversationStyle.entries.forEach { candidate ->
                            FilterChip(
                                selected = candidate == style,
                                onClick = { onSelectStyle(candidate) },
                                label = { Text(candidate.label) },
                                modifier = Modifier.testTag("roundtable_style_${candidate.name}")
                            )
                        }
                    }
                    Text(
                        text = style.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Rounds",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2).forEach { count ->
                            FilterChip(
                                selected = rounds == count,
                                onClick = { onSelectRounds(count) },
                                label = { Text("$count Round${if (count == 1) "" else "s"}") },
                                modifier = Modifier.testTag("roundtable_rounds_$count")
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Final Consensus Synthesis",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Summarize agreements, disagreements, and next steps.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = includeConsensus,
                        onCheckedChange = onToggleConsensus,
                        modifier = Modifier.testTag("roundtable_consensus_switch")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Participants (${selectedParticipants.size} selected)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenModelManager()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Manage")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        enabledModels.forEach { model ->
                            FilterChip(
                                selected = model.inRoundtable,
                                onClick = { onToggleParticipant(model.id, !model.inRoundtable) },
                                label = { Text("${model.displayName} (${model.providerEnum().label})") },
                                modifier = Modifier.testTag("roundtable_participant_${model.id}")
                            )
                        }
                    }

                    if (!canStart) {
                        Text(
                            text = "Select at least 2 enabled models to start a conversation.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    label = { Text("Topic or Question (optional to launch now)") },
                    placeholder = { Text("e.g. Should I learn Kotlin or Rust first for backend work?") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("roundtable_topic_input")
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Done")
                    }
                    Button(
                        onClick = {
                            onStartConversation(topicInput.trim())
                            onDismiss()
                        },
                        enabled = canStart && topicInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("start_roundtable_button")
                    ) {
                        Text("Start Model Chat")
                    }
                }
            }
        }
    }
}
